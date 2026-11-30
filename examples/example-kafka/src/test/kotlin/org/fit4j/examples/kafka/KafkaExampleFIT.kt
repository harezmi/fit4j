package org.fit4j.examples.kafka


import com.google.protobuf.Message
import com.google.protobuf.StringValue
import org.apache.kafka.common.serialization.Deserializer
import org.apache.kafka.common.serialization.Serializer
import org.fit4j.annotation.FIT
import org.fit4j.kafka.KafkaMessageTracker
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.test.context.EmbeddedKafka

@FIT
@EmbeddedKafka
class KafkaExampleFIT {

    @Autowired
    private lateinit var kafkaTemplate: KafkaTemplate<String, Message>

    @Autowired
    private lateinit var kafkaMessageTracker: KafkaMessageTracker

    @Test
    fun `it should work`() {
        val message = StringValue.of("Foo")
        kafkaTemplate.send("sample-topic-1", message).get()

        val messageReceived = kafkaMessageTracker.waitForReceiving(message)
        Assertions.assertEquals(message,messageReceived?.data)
    }
}


class MessageDeserializer : Deserializer<Any> {
    override fun deserialize(topic: String, data: ByteArray?): Any {
        return StringValue.parseFrom(data)
    }
}


class MessageSerializer : Serializer<Any> {
    override fun serialize(topic: String?, data: Any?): ByteArray {
        if (data is Message) {
            return data.toByteArray()
        } else if (data is String) {
            return data.toByteArray()
        }
        return data as ByteArray
    }
}
