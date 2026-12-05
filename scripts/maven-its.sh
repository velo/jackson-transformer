#!/bin/bash
#
# First, ./mvnw installs the reactor. Then the Maven wrapper runs the Maven
# plugin and extension invoker integration tests, on the Maven version a
# ci/maven-*/Dockerfile tag names.

set -euo pipefail

REPO_ROOT="$(realpath "$(dirname "${BASH_SOURCE[0]}")/..")"
readonly REPO_ROOT

usage() {
  cat <<EOF
Usage: $(basename "$0") MAVEN_DIR...

Runs the invoker ITs of jackson-transformer-maven-plugin on the Maven version
each MAVEN_DIR/Dockerfile tag names, e.g. ci/maven-3.9 ci/maven-4. The wrapper
keeps each distribution in ~/.m2/wrapper/dists, and the ITs keep what they
download in ~/.m2/it-repository, which survives clean.
Install the reactor first: ./mvnw install -DskipTests -Dinvoker.skip

Example:
  $(basename "$0") ci/maven-3.9 ci/maven-3.10 ci/maven-4
EOF
}

log() {
  echo "$(basename "$0"): $*" >&2
}

run_plugin_its_on_maven_of_dir() (
  local dockerfile="${REPO_ROOT}/$1/Dockerfile"
  local image
  image="$(sed -n 's/^FROM //p' "${dockerfile}")"
  if [[ -z "${image}" ]]; then
    log "no FROM line in ${dockerfile}"
    return 2
  fi
  local maven_version="${image#*:}"
  maven_version="${maven_version%%-eclipse-temurin*}"
  log "running ITs on Maven ${maven_version}"
  local wrapper_dir
  wrapper_dir="$(mktemp -d)"
  trap 'rm -rf "${wrapper_dir}"' EXIT
  mkdir -p "${wrapper_dir}/.mvn/wrapper"
  cp "${REPO_ROOT}/mvnw" "${wrapper_dir}/mvnw"
  printf 'distributionType=only-script\ndistributionUrl=%s\n' \
    "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${maven_version}/apache-maven-${maven_version}-bin.zip" \
    >"${wrapper_dir}/.mvn/wrapper/maven-wrapper.properties"
  "${wrapper_dir}/mvnw" -B -ntp \
    -Dinvoker.localRepositoryPath="${HOME}/.m2/it-repository" \
    -f "${REPO_ROOT}/jackson-transformer-maven-plugin/pom.xml" clean verify
)

main() {
  if [[ "${1:-}" == '-h' || "${1:-}" == '--help' ]]; then
    usage
    exit 0
  fi
  if (( $# == 0 )); then
    usage >&2
    exit 2
  fi
  local dir
  for dir in "$@"; do
    run_plugin_its_on_maven_of_dir "${dir%/}"
  done
}

main "$@"
