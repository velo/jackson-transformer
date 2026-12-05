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
    install_reactor_and_generate_javadoc
  fi
  copy_built_javadoc_into_docs_api
}

install_reactor_and_generate_javadoc() {
  local mvnw="${REPO_ROOT}/mvnw"
  local gradle_plugin_dir="${REPO_ROOT}/jackson-transformer-gradle-plugin"

  "${mvnw}" -B -q -o -T 1C -f "${REPO_ROOT}/pom.xml" install \
    -DskipTests -Dinvoker.skip
  "${mvnw}" -B -q -o -f "${REPO_ROOT}/jackson-transformer-core/pom.xml" \
    org.apache.maven.plugins:maven-javadoc-plugin:javadoc
  "${mvnw}" -B -q -o -f "${REPO_ROOT}/jackson-transformer-ant/pom.xml" \
    org.apache.maven.plugins:maven-javadoc-plugin:javadoc
  "${gradle_plugin_dir}/gradlew" -q -p "${gradle_plugin_dir}" javadoc
}

copy_built_javadoc_into_docs_api() {
  local gradle_plugin_dir="${REPO_ROOT}/jackson-transformer-gradle-plugin"
  local docs_api_dir="${REPO_ROOT}/docs/api"
  mkdir -p "${docs_api_dir}"
  cp -r "${REPO_ROOT}/jackson-transformer-core/target/reports/apidocs" \
    "${docs_api_dir}/core"
  cp -r "${REPO_ROOT}/jackson-transformer-ant/target/reports/apidocs" \
    "${docs_api_dir}/ant"
  cp -r "${gradle_plugin_dir}/build/docs/javadoc" "${docs_api_dir}/gradle-plugin"
}

main "$@"
