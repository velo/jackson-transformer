#!/bin/bash
#
# Builds the javadoc and the plugin descriptor the docs site embeds, into docs/api.

set -euo pipefail

REPO_ROOT="$(realpath "$(dirname "${BASH_SOURCE[0]}")/..")"
readonly REPO_ROOT

main() {
  if [[ "${1:-}" == '-h' || "${1:-}" == '--help' ]]; then
    echo "Usage: $(basename "$0") [collect]"
    echo "Builds the reactor and copies the javadoc into ${REPO_ROOT}/docs/api."
    echo "With collect, only copies javadoc that CI already built."
    exit 0
  fi
  if [[ "${1:-}" != 'collect' ]]; then
    build
  fi
  collect
}

build() {
  local mvnw="${REPO_ROOT}/mvnw"
  local gradle_build="${REPO_ROOT}/jackson-transformer-gradle-plugin"

  "${mvnw}" -B -q -o -T 1C -f "${REPO_ROOT}/pom.xml" install \
    -DskipTests -Dinvoker.skip
  "${mvnw}" -B -q -o -f "${REPO_ROOT}/jackson-transformer-core/pom.xml" \
    org.apache.maven.plugins:maven-javadoc-plugin:javadoc
  "${mvnw}" -B -q -o -f "${REPO_ROOT}/jackson-transformer-ant/pom.xml" \
    org.apache.maven.plugins:maven-javadoc-plugin:javadoc
  "${gradle_build}/gradlew" -q -p "${gradle_build}" javadoc
}

collect() {
  local gradle_build="${REPO_ROOT}/jackson-transformer-gradle-plugin"
  local api="${REPO_ROOT}/docs/api"
  mkdir -p "${api}"
  cp -r "${REPO_ROOT}/jackson-transformer-core/target/reports/apidocs" \
    "${api}/core"
  cp -r "${REPO_ROOT}/jackson-transformer-ant/target/reports/apidocs" \
    "${api}/ant"
  cp -r "${gradle_build}/build/docs/javadoc" "${api}/gradle-plugin"
}

main "$@"
