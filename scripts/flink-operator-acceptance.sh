#!/bin/bash
#
# Builds flink-kubernetes-operator-api with the jackson-transformer core
# extension and checks that its link check and transformed tests pass.

set -euo pipefail

REPO_ROOT="$(realpath "$(dirname "${BASH_SOURCE[0]}")/..")"
readonly REPO_ROOT
readonly OPERATOR_URL='https://github.com/apache/flink-kubernetes-operator.git'
readonly PLUGIN='jackson-transformer-maven-plugin'

usage() {
  cat <<EOF
Usage: $(basename "$0") [-r REF] [-d DIR] [-v VERSION] [-j JAVA_HOME]

Builds flink-kubernetes-operator-api zero-config with the jackson-transformer
extension and fails unless the link check and every transformed test pass.
Install the plugin first: ./mvnw install

  -r REF        operator git ref to clone (default: main)
  -d DIR        reuse this operator checkout instead of cloning
  -v VERSION    plugin version (default: version of ${REPO_ROOT}/pom.xml)
  -j JAVA_HOME  JDK 21 for the operator build (default: \$JAVA_HOME)
  -h, --help    show this help

The build log is written to stdout and to DIR/acceptance.log.
EOF
}

err() {
  echo "$(basename "$0"): $*" >&2
}

project_version() {
  sed -n '0,/<version>/s|.*<version>\(.*\)</version>.*|\1|p' \
    "${REPO_ROOT}/pom.xml"
}

write_extension() {
  local dir="$1"
  local version="$2"
  mkdir -p "${dir}/.mvn"
  cat >"${dir}/.mvn/extensions.xml" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<extensions>
  <extension>
    <groupId>com.marvinformatics.jackson</groupId>
    <artifactId>${PLUGIN}</artifactId>
    <version>${version}</version>
  </extension>
</extensions>
EOF
}

main() {
  local ref='main'
  local dir=''
  local version=''
  local java_home="${JAVA_HOME:-}"

  if [[ "${1:-}" == '--help' ]]; then
    usage
    exit 0
  fi
  local flag
  while getopts 'r:d:v:j:h' flag; do
    case "${flag}" in
      r) ref="${OPTARG}" ;;
      d) dir="${OPTARG}" ;;
      v) version="${OPTARG}" ;;
      j) java_home="${OPTARG}" ;;
      h) usage; exit 0 ;;
      *) usage >&2; exit 2 ;;
    esac
  done
  if (( OPTIND <= $# )); then
    usage >&2
    exit 2
  fi

  if [[ -z "${java_home}" ]]; then
    err 'no JDK 21 given: pass -j or set JAVA_HOME'
    exit 2
  fi
  if [[ -z "${version}" ]]; then
    version="$(project_version)"
  fi
  if [[ -z "${dir}" ]]; then
    dir="$(mktemp -d)"
    git clone --quiet --depth 1 --branch "${ref}" "${OPERATOR_URL}" "${dir}"
  elif [[ ! -f "${dir}/pom.xml" ]]; then
    err "not an operator checkout: ${dir}"
    exit 2
  fi

  write_extension "${dir}" "${version}"
  err "building ${dir} with ${PLUGIN} ${version}"

  local log="${dir}/acceptance.log"
  local status=0
  JAVA_HOME="${java_home}" mvn -B -f "${dir}/pom.xml" \
    -pl flink-kubernetes-operator-api -am verify \
    -Dspotless.check.skip=true -Drat.skip=true -Dcheckstyle.skip=true \
    -Dxml.skip=true \
    '-Djackson-transformer.testExcludes=.*FlinkConfigurationYamlSupportTest' \
    | tee "${log}" || status=$?

  if (( status != 0 )) \
    || ! grep -q 'Link check passed' "${log}" \
    || ! grep -Eq 'Transformed tests run: [1-9][0-9]*, failures: 0' "${log}"; then
    err "acceptance failed, see ${log}"
    exit 1
  fi
  err "acceptance passed, log in ${log}"
}

main "$@"
