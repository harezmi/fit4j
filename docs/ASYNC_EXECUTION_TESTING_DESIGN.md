# fit4j — Async Execution Testing Support

**Durum** · Tasarım önerisi. Aşağıdaki API'ler, konfigürasyon anahtarları ve testler planlanan geliştirmeyi tarif eder. Mevcut sürümde kullanılabilir oldukları varsayılmamalıdır.

## 1. Amaç ve mimari sınır

Business Core bir ödeme tamamlandığında hangi bildirimin gönderileceğine ve sonucun nasıl yorumlanacağına karar verir. Execution Shell bu işin hangi executor üzerinde başlatılacağını ve sonucun çağırana nasıl iletileceğini belirler. Bu ayrım, aynı işlevi farklı yürütme politikaları altında test etmeyi mümkün kılar.

```mermaid
flowchart LR
    A[Çağıran] --> S[Async Execution Shell]
    S --> E[Spring TaskExecutor]
    E --> B[Business Core]
    B --> H[HTTP Client]
    H --> P[Bildirim sağlayıcısı]
```

Örnek servis sınırı aşağıdaki gibidir.

```kotlin
@Service
class AsyncPaymentNotificationService(
    private val processor: PaymentNotificationProcessor
) {
    @Async("notificationExecutor")
    fun notifyPaymentCompleted(paymentId: Long): CompletableFuture<NotificationResult> =
        CompletableFuture.completedFuture(processor.process(paymentId))
}
```

| Test düzeyi | Gerçek bileşenler | Kontrol edilen sınır | Testin yanıtladığı soru |
|---|---|---|---|
| Business Core | Processor | Dış servis | İş kuralları ve sonuç doğru mu? |
| Shell kontratı | Spring proxy veya doğrudan executor kullanan servis, gerçek executor | Mock veya fake processor | İş başka bir thread'de çalışırken çağıran geri dönebiliyor mu? |
| Uçtan uca | Shell, executor, processor ve HTTP client | fit4j HTTP mock | Worker doğru testin stub'ına erişiyor ve beklenen isteği gönderiyor mu? |

Referans POC olan `business-core-execution-shell-sample` içinde `AsyncPaymentNotificationContract` hem anotasyonlu hem programatik modeli kapsar. `PaymentNotificationExecutionModelsIT` yanlış implementasyonları ayırt etmek için, `AsyncPaymentNotificationE2EIT` ve `FireAndForgetPaymentNotificationIT` ise entegrasyon sınırlarını belirlemek için kullanılabilir.

## 2. Problem ve başarı ölçütü

Başarılı bir `future.get()` sonucu, işin nerede yürütüldüğünü göstermez. Thread kimliğini karşılaştırmak da çağıranın worker'ı bekleyip beklemediğini açıklamaz. Örneğin executor'a iş gönderip hemen `join()` çağıran bir servis ikinci kontrolü geçer.

| Model | Ayrı worker | Core bekletilirken çağıran döner | Karar |
|---|---|---|---|
| Satır içi çağrı ve completedFuture | Hayır | Hayır | Başarısız |
| Executor ve ardından join | Evet | Hayır | Başarısız |
| Erken tamamlanan bağımsız future | Evet | Evet | Future erken tamamlandığı için başarısız |
| Doğru yapılandırılmış @Async | Evet | Evet | Başarılı |
| Doğrudan submitCompletable | Evet | Evet | Başarılı |

Bugünkü testlerde iki latch, bağımsız caller executor, iç içe future'lar, thread kaydı, süre sınırları ve finally bloğu her servis için tekrar kuruluyor. fit4j bu koordinasyonu üstlenmeli. Parametreler, iş sonucu ve çağrı sayısı test yazarının kontrolünde kalmalı.

## 3. Önerilen yetenekler

1. **AsyncProbe** kontrollü bir core çağrısı üzerinden shell kontratını doğrular.
2. **Context propagation** seçili executor'larda fit4j test kimliğini taşır. Gerçek core ile yapılan testler probe olmadan bu özelliği kullanabilir.
3. **Task lifecycle management** testin başlattığı işleri izler. Özellikle future döndürmeyen servisler için gereklidir.

İlk teslimat probe ve context propagation yeteneklerini kapsar. Task takibi sonraki aşamadır. Reactive akışlar, coroutine, dağıtık mesajlaşma, scheduling, retry, transaction aktarımı ve yük testleri ilk kapsamın dışındadır.

## 4. Kullanıcı API'si

### Başarılı çağrı

```kotlin
@FIT
@EnableFit4jAsync
class AsyncPaymentNotificationServiceIT {
    @Autowired lateinit var service: AsyncPaymentNotificationService
    @Autowired lateinit var async: AsyncTestSupport
    @MockkBean lateinit var processor: PaymentNotificationProcessor

    @Test
    fun `should execute notification asynchronously`() {
        val expected = NotificationResult(true)
        val probe = async.probe<NotificationResult>()

        every { processor.process(123L) } answers {
            probe.holdReturning(expected)
        }

        val execution = probe.verifyFuture {
            service.notifyPaymentCompleted(123L)
        }

        assertSame(expected, execution.result)
        verify(exactly = 1) { processor.process(123L) }
        confirmVerified(processor)
    }
}
```

MockK yalnızca örnekte kullanılır. Bir fake implementasyon da aynı probe'u çağırabilir. fit4j çekirdeğine mocking kütüphanesi bağımlılığı eklenmez.

### Hata aktarımı

```kotlin
@Test
fun `should propagate notification failure`() {
    val failure = IllegalStateException("Provider unavailable")
    val probe = async.probe<NotificationResult>()

    every { processor.process(123L) } answers {
        probe.holdThrowing(failure)
    }

    val execution = probe.verifyFailure {
        service.notifyPaymentCompleted(123L)
    }

    assertSame(failure, execution.cause)
    verify(exactly = 1) { processor.process(123L) }
}
```

`verifyFailure` worker'a girildiğini ve servis future'ının exceptional completion ile sonuçlandığını doğrular. Senkron exception, submission rejection, cancellation ve timeout ayrı raporlanır. Yalnızca future altyapısının eklediği sarmalayıcılar açılır. Domain exception zinciri korunur.

### Önerilen public tipler

```kotlin
interface AsyncTestSupport {
    fun <T> probe(): AsyncProbe<T>
    fun <T> probe(timeout: Duration): AsyncProbe<T>
}

interface AsyncProbe<T> {
    fun holdReturning(result: T): T
    fun holdThrowing(exception: Throwable): Nothing
    fun verifyFuture(invocation: () -> CompletableFuture<T>): AsyncExecution<T>
    fun verifyFailure(invocation: () -> CompletableFuture<T>): AsyncFailure
}

data class ThreadInfo(val id: Long, val name: String)
data class AsyncExecution<T>(
    val result: T,
    val caller: ThreadInfo,
    val worker: ThreadInfo,
    val invocationCount: Int
)
data class AsyncFailure(
    val cause: Throwable,
    val caller: ThreadInfo,
    val worker: ThreadInfo
)
```

Her probe tek senaryoda kullanılır. İkinci doğrulama girişimi açık bir kullanım hatası üretir. Thread bilgisi immutable snapshot olarak saklanır. Çağrı sayısı yalnızca probe'a ulaşan çağrıları kapsar. Beklenmeyen argümanlar için mock doğrulaması sürdürülür.

## 5. Koordinasyon algoritması

```mermaid
sequenceDiagram
    participant T as Test ve probe
    participant C as Caller
    participant S as Async shell
    participant W as Worker ve core
    T->>C: submitCompletable(Callable)
    C->>S: Servisi çağır
    S->>W: Task gönder
    par Bağımsız olaylar
        S-->>C: Servis future'ı
        C-->>T: Çağrı geri döndü
    and
        W->>T: Core girişini ve thread bilgisini kaydet
        Note over W: Serbest bırakma sinyalini bekle
    end
    T->>T: Thread ve future durumunu doğrula
    T->>W: Her çıkış yolunda serbest bırak
    W-->>T: Sonuç veya hata
```

1. Test thread'i koordinasyonu yürütür. Spring managed bağımsız bir AsyncTaskExecutor üzerinde `submitCompletable(Callable { invocation() })` çağrılır. Caller kimliği lambda içinde servis çağrısından hemen önce kaydedilir.
2. Dış future servis metodunun geri döndüğünü, iç future business işleminin sonucunu temsil eder. Bu iki sinyali doğrulamadan önce birleştirmek bloklanan caller'ı gizler.
3. Core'a giren ilk thread kimliğini kaydeder ve bir başlangıç sinyali verir. Caller ile aynı thread tespit edilirse beklemeden hata bildirilir. İkinci giriş ilk kaydı ezmemelidir.
4. Core girişi ve caller dönüşü herhangi bir sırada gerçekleşebilir. Koordinatör iki sinyali ortak bir monotonic deadline ile bekler. Senkron hata veya rejection görülürse erken sonlandırır.
5. Core beklerken servis future'ının henüz tamamlanmadığı doğrulanır. Bu kontrol gözlem anındaki durumu gösterir. Sonucun doğruluğu ayrıca sınanır.
6. Başarı, timeout, interruption veya assertion hatasında kapı finally içinde açılır. Worker için ayrı bir güvenlik süresi bulunur. Bu süre dolarsa test başarısız sayılır.
7. Kalan süre içinde terminal sonuç alınır. Cleanup hataları asıl hataya suppressed olarak eklenir. Bekleme için Thread.sleep kullanılmaz.

```mermaid
stateDiagram-v2
    [*] --> Invoking
    Invoking --> CoreHeld: Core önce başladı
    Invoking --> CallerReturned: Caller önce döndü
    CoreHeld --> Ready: Caller döndü
    CallerReturned --> Ready: Core başladı
    Ready --> Released: Kontroller geçti
    Released --> Completed: Sonuç alındı
    Invoking --> Cleanup: Hata
    CoreHeld --> Cleanup: Timeout
    CallerReturned --> Cleanup: Timeout
    Ready --> Cleanup: Assertion hatası
    Released --> Cleanup: Beklenmeyen sonuç
    Cleanup --> [*]
    Completed --> [*]
```

## 6. Test kimliğinin taşınması

[Fit4jTestExecutionRegistry](../src/main/kotlin/org/fit4j/context/Fit4jTestExecutionRegistry.kt) testin execution ID'sini ve bu kimlikle ilişkili state'i yönetir. Uygulamanın kendi executor'ına geçişte thread-bound kimlik kendiliğinden taşınmaz. Worker'dan yapılan HTTP çağrısı bu nedenle doğru stub ve failed call kaydıyla ilişkilendirilemeyebilir.

```kotlin
internal class Fit4jTaskDecorator : TaskDecorator {
    override fun decorate(task: Runnable): Runnable {
        val id = Fit4jTestExecutionRegistry.currentExecutionId()
        return Runnable {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                task.run()
            }
        }
    }
}
```

Kimlik submission anında yakalanır. Registry önceki thread değerini finally içinde geri yükler. Probe kullanıldığında testten caller'a geçiş de aynı kurala tabidir. Aktif test kimliği bulunmayan görevler herhangi bir global testle eşlenmez.

```mermaid
flowchart LR
    T[Test ABC] --> C[Caller ABC]
    C --> D[fit4j decorator]
    D --> M[Uygulamanın MDC decorator'ı]
    M --> W[Worker ABC]
    W --> H[HTTP mock ABC]
    W --> R[Önceki context'i geri yükle]
```

POC'deki notificationExecutor mevcut bir MDC decorator kullanır. İlk sürümde açık composition tercih edilir. Mevcut decorator üzerine sessizce yazılmaz. Otomatik entegrasyon ancak mevcut davranışı koruduğu doğrulanan executor tiplerinde sunulur. Transaction ve güvenlik context'lerinin kopyalanması bu özelliğin sorumluluğuna girmez.

### Uçtan uca kabul senaryosu

Gerçek processor ve HTTP client ile çalışan bir FIT testinde sağlayıcı yanıtını mevcut HTTP DSL üzerinden hazırla. Servisi çağır, future sonucunu sınırlı süre içinde bekle ve HTTP isteğinin beklenen ödeme kimliğiyle kaydedildiğini doğrula. Aynı senaryoyu stub olmadan çalıştır. Worker'daki beklenmeyen etkileşim aynı testin failed call raporuna girmeli. Sonraki test aynı worker'ı kullansa bile önceki stub'a erişememeli.

## 7. Spring konfigürasyonu

Özellik varsayılan olarak kapalıdır. Önerilen etkinleştirme biçimi aşağıdadır.

```kotlin
@FIT
@EnableFit4jAsync(executors = ["notificationExecutor"])
class PaymentServiceIT
```

```properties
fit4j.async.enabled=true
fit4j.async.timeout=5s
fit4j.async.probe-release-timeout=15s
fit4j.async.context-propagation.enabled=true
fit4j.async.executors=notificationExecutor
fit4j.async.tracking.enabled=false
fit4j.async.tracking.await-timeout=10s
```

Bu değerler örnektir. Probe'a verilen süre merkezi timeout'u geçersiz kılar. Executor seçiminde açık annotation listesi properties listesinden öncelikli olmalıdır. Boş listeyle yalnızca probe kullanılabilmeli. İsmi verilmiş ancak bulunamayan executor anlaşılır bir konfigürasyon hatası üretmelidir.

Caller executor Spring tarafından yönetilmeli, worker havuzundan bağımsız olmalı ve uygulamanın varsayılan @Async executor seçimini etkilememelidir. Önerilen çözüm executor'ı lifecycle'ı Spring tarafından yönetilen bir yardımcı bileşenin içinde tutmaktır. Test başına yeni thread pool açılmaz. Uygulamanın queue, rejection ve decorator ayarları korunur.

## 8. Task lifecycle ve fire-and-forget

[Fit4JTestExtension](../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) normal ve hatalı test çıkışlarında failed call kontrolü yapar. Future döndürmeyen işlemlerde test metodu bu kontrolden önce sona erebilir. İzleme açıkken her iki çıkış yolu tek sefer çalışan bir sonlandırma mekanizmasını paylaşmalıdır.

```mermaid
flowchart TD
    A[Test metodu sona erdi] --> B[Açık probe kapılarını serbest bırak]
    B --> C[İzlenen task'ları süre sınırıyla bekle]
    C --> D{Bekleyen iş var mı?}
    D -->|Evet| E[Task ve executor bilgilerini raporla]
    D -->|Hayır| F[Worker hatalarını değerlendir]
    E --> F
    F --> G[Failed external call kontrolü]
    G --> H[Test scope ve fixture temizliği]
```

- Task submission öncesinde execution ID ve executor adıyla kaydedilir. Kuyruktaki işler de sayılır.
- Rejection ve başlamadan iptal kayıtları kapatır. Çalışırken iptal edilen future, worker'ın gerçekten durduğunu kanıtlamaz.
- İç içe submission sırasında çocuk kaydı ebeveyn bitmeden açılır. Sıfır task kontrolü ile scope kapanışı atomik olmalıdır.
- Beklenen exceptional completion ikinci defa test hatası sayılmaz. Fire-and-forget hatalarının gözlemi mevcut AsyncUncaughtExceptionHandler davranışını korumalıdır.
- Timeout sonrası açık işler raporlanır. Kapanmış scope yeniden etkinleştirilmez. Geç biten task'ın dış sistemde yaratabileceği etkiler yalnızca kimlik izolasyonuyla engellenemez.
- Test başarısızsa ilk hata korunur. Worker ve cleanup hataları ek tanı bilgisi olarak iliştirilir. Veritabanı temizliği ile callback sırası entegrasyon testinde doğrulanır.

TaskDecorator context taşır. Submission rejection, başlamadan iptal ve future içine alınan exception'ların tümüne erişim için ayrıca submission seviyesinde entegrasyon gerekir. Bu nedenle aşağıdaki API ikinci aşamada ele alınmalıdır.

```kotlin
val probe = async.probe<Unit>()
every { processor.process(123L) } answers {
    probe.holdReturning(Unit)
    NotificationResult(true)
}
probe.verifyFireAndForget { service.sendNotification(123L) }
verify(exactly = 1) { processor.process(123L) }
```

Probe core girişini gözlemler. Shell'in core sonrasındaki kodu dahil task'ın tamamlandığını lifecycle takibi doğrular. Benzer şekilde ilerideki `assertExecutedOn("notificationExecutor")` kontrolü gerçek executor kaydına dayanmalıdır. Thread adı yalnızca tanı amacıyla kullanılabilir.

## 9. Hata mesajları

| Gözlem | Raporlanacak tanı |
|---|---|
| Caller ve worker aynı | İki thread kimliği, satır içi çalışma ve olası CallerRunsPolicy |
| Core başladı, caller dönmedi | Thread adları, süre, join veya get ile bekleme olasılığı |
| Caller döndü, core başlamadı | Core girişinin gözlenmediği, eşleşmeyen mock veya kuyruk olasılığı |
| Core beklerken future tamamlandı | Erken completion ve terminal durum |
| Submission reddedildi | Executor adı ve özgün rejection |
| Scope kapanırken iş kaldı | Execution ID, task ID, executor, kuyruk veya çalışma durumu ve geçen süre |

Örnek çıktı

```text
Async execution verification failed
Business operation started but the caller did not return while processing was held.
Caller thread    fit4j-caller-1
Worker thread    notification-1
Timeout          5s
Check for join(), get(), or other blocking operations.
```

## 10. Alternatifler ve paket sınırları

| Seçenek | Değerlendirme |
|---|---|
| Polling | Nihai etki için yararlı. Caller dönüşü ile core tamamlanması arasındaki sıralamayı tek başına göstermez. |
| SyncTaskExecutor | Core testlerini basitleştirir. Shell kontratında gerçek çalışma modelini değiştirir. |
| AOP interception | Mock ihtiyacını azaltabilir. Proxy sırası ve bean seçimi karmaşıklığı getirir. |
| MockK extension | Kotlin kullanımını kolaylaştırabilir. Ortak API'yi mocking kütüphanesinden bağımsız tutmak daha taşınabilirdir. |
| AsyncProbe ve seçili executor entegrasyonu | Kontrollü core gözlemi ile gerçek servis entegrasyonunun ayrı kullanılmasını sağlar. |

Önerilen paketler

```text
org.fit4j.async
├── AsyncTestSupport, AsyncProbe, AsyncExecution, AsyncFailure, ThreadInfo
├── EnableFit4jAsync
├── config     Fit4jAsyncConfiguration, Fit4jAsyncProperties
├── internal   DefaultAsyncTestSupport, DefaultAsyncProbe,
│              AsyncInvocationCoordinator, AsyncExecutionDiagnostics
├── context    Fit4jTaskDecorator
└── tracking   AsyncTaskRegistry, AsyncTaskHandle, AsyncTaskInfo
```

Koordinasyon ve tracking tipleri internal kalır. Public tipler [API yüzeyi](API_SURFACE.md) ve API snapshot kontrolleriyle birlikte değerlendirilir. Mevcut sıralı test çalışma modelinin sınırları korunur. Worker izolasyonu paralel JUnit test desteği anlamına gelmez.

## 11. Test stratejisi

Aşağıdakiler önerilen test metotlarıdır. Uygulama tamamlandığında kullanıcı rehberinden gerçek metotlara bağlantı verilmelidir.

| Test metodu | Behavior under test |
|---|---|
| AsyncProbeTest.shouldDetectAsyncExecution | Core farklı thread'de çalışır, caller serbest kalır ve doğru sonuç döner. |
| AsyncProbeTest.shouldRejectInlineExecution | Aynı thread üzerindeki giriş deadlock olmadan hata verir. |
| AsyncProbeTest.shouldDetectBlockingCaller | Worker başladıktan sonra join ile bekleyen caller tespit edilir. |
| AsyncProbeTest.shouldAcceptCallerFirst | Caller erken döndüğünde worker girişine kadar beklenir. |
| AsyncProbeTest.shouldAcceptWorkerFirst | Worker önce başladığında caller dönüşüne kadar kapı tutulur. |
| AsyncProbeTest.shouldRejectPrematureCompletion | Core beklerken tamamlanmış future kabul edilmez. |
| AsyncProbeTest.shouldExposeOriginalFailure | Exceptional completion özgün domain hatasını korur. |
| AsyncProbeTest.shouldReleaseOnFailure | Assertion veya timeout sonrasında worker serbest kalır. |
| AsyncProbeTest.shouldReportMissingInvocation | Core girişinin hiç gözlenmemesi açıkça raporlanır. |
| AsyncServiceIT.shouldSupportAnnotatedService | Gerçek Spring proxy üzerinden kontrat geçer. |
| AsyncServiceIT.shouldSupportExplicitExecutor | Aynı kontrat submitCompletable kullanan serviste geçer. |
| AsyncServiceIT.shouldPreserveDefaultExecutor | Yardımcı executor eklendiğinde uygulamanın executor seçimi değişmez. |
| AsyncServiceIT.shouldPreserveDecorator | Uygulamanın MDC taşıma ve temizleme davranışı korunur. |
| AsyncContextIT.shouldResolveHttpStub | Worker doğru execution ID ile kendi stub'ına ulaşır. |
| AsyncContextIT.shouldRecordUnexpectedCall | Beklenmeyen HTTP çağrısı ilgili FIT testini başarısız kılar. |
| AsyncContextIT.shouldRestorePreviousContext | Exception sonrasında bile önceki thread değeri geri yüklenir. |
| AsyncContextIT.shouldIsolateReusedWorker | Aynı worker'ı kullanan ardışık testlerde state taşınmaz. |
| AsyncContextIT.shouldIsolateLateTask | Kapanan testin işi yeni testin state'ine bağlanmaz. |
| AsyncLifecycleIT.shouldTrackNestedTasks | Ebeveyn bittikten sonra çocuk görev tamamlanana kadar beklenir. |
| AsyncLifecycleIT.shouldCloseRejectedAndCancelledTasks | Reddedilen ve başlamadan iptal edilen görevler sahte timeout üretmez. |
| AsyncLifecycleIT.shouldPreservePrimaryFailure | Test hatası ile cleanup hatası aynı anda oluştuğunda ilk hata korunur. |

## 12. Uygulama planı

### Faz 1 — Async Execution Verification

- [ ] 1. Minimal core, anotasyonlu shell, programatik shell ve hatalı örnek fixture'larını oluştur.
- [ ] 2. Bağımsız Spring managed caller executor'ı hazırla.
- [ ] 3. Tek kullanımlık AsyncProbe ve kontrollü bekletme mekanizmasını kur.
- [ ] 4. Worker ve caller thread kimliklerini doğrula.
- [ ] 5. Caller dönüşünü ve erken future completion durumunu doğrula.
- [ ] 6. Sonuç aktarımını ekle.
- [ ] 7. Worker hatalarını senkron hatalardan ayır.
- [ ] 8. Timeout, cleanup ve tanı mesajlarını tamamla.
- [ ] 9. Aynı kontratı iki geçerli ve iki hatalı yürütme modelinde çalıştır.

### Faz 2 — fit4j Context Integration

- [ ] 10. Fit4jTaskDecorator ile execution ID aktarımını ekle.
- [ ] 11. Mevcut decorator'larla composition davranışını doğrula.
- [ ] 12. Gerçek HTTP client ve fit4j stub entegrasyonunu test et.
- [ ] 13. Scope izolasyonu, thread reuse ve geç tamamlanan işler için test ekle.
- [ ] 14. Opt-in annotation ve properties desteğini tamamla.

### Faz 3 — Async Task Lifecycle

- [ ] 15. Execution ID bazlı task registry oluştur.
- [ ] 16. Submission, kuyruk ve fiziksel tamamlanma durumlarını izle.
- [ ] 17. Fire-and-forget doğrulaması ekle.
- [ ] 18. JUnit extension ve temizlik sırasını entegre et.
- [ ] 19. Bekleyen task ve timeout raporlarını ekle.
- [ ] 20. Nested task, cancellation ve rejection senaryolarını doğrula.

### Faz 4 — Stabilizasyon

- [ ] 21. Public API ve uyumluluk kontrollerini çalıştır.
- [ ] 22. Java ve Kotlin kullanım örneklerini doğrula.
- [ ] 23. İngilizce kullanıcı rehberi, diyagramlar ve test metodu bağlantılarını hazırla.
- [ ] 24. Business Core – Execution Shell POC üzerinde aynı kontratları çalıştır.

İlk geliştirmeler fit4j'nin desteklediği sürüm hattındaki fixture'larla yapılmalı. POC entegrasyonundan önce [uyumluluk belgesi](../COMPATIBILITY.md) ile POC'nin Spring Boot sürümü karşılaştırılmalı. POC için gereken sürüm yükseltmesi ayrı karara bağlanmalı.

**İlk teslimatın kabul koşulu** — Anotasyonlu ve programatik shell aynı doğrulamadan geçmeli. Satır içi çalışma, join ile bloklama ve erken tamamlanma farklı tanılarla başarısız olmalı. Gerçek worker üzerinden yapılan HTTP çağrısı doğru test scope'una ulaşmalı. Özellik kapalıyken mevcut FIT test davranışı korunmalı.
