#!/usr/bin/env bash
set -euo pipefail

version="${1:?FIT4J version is required}"
artifacts=(
  "build/libs/fit4j-${version}.jar"
  "build/libs/fit4j-${version}-sources.jar"
  "build/libs/fit4j-${version}-javadoc.jar"
  "build/publications/maven/pom-default.xml"
  "build/publications/maven/module.json"
)

for artifact in "${artifacts[@]}"; do
  signature="${artifact}.asc"
  if [[ ! -s "${artifact}" || ! -s "${signature}" ]]; then
    echo "Missing artifact or detached signature: ${artifact}" >&2
    exit 1
  fi
  gpg --batch --verify "${signature}" "${artifact}"
done

echo "Verified ${#artifacts[@]} detached publication signatures."
