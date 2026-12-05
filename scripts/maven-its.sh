#!/bin/bash
#
# Runs the Maven plugin and extension invoker ITs on the Maven version a
# ci/maven-*/Dockerfile tag names, through the Maven wrapper, after the reactor
# is installed with ./mvnw.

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

err() {
  echo "$(basename "$0"): $*" >&2
}

run_its() {
  local dockerfile="${REPO_ROOT}/$1/Dockerfile"
  local image
  image="$(sed -n 's/^FROM //p' "${dockerfile}")"
  if [[ -z "${image}" ]]; then
    err "no FROM line in ${dockerfile}"
    return 2
  fi
  local version="${image#*:}"
  version="${version%%-eclipse-temurin*}"
  err "running ITs on Maven ${version}"
  local wrapper
  wrapper="$(mktemp -d)"
  mkdir -p "${wrapper}/.mvn/wrapper"
  cp "${REPO_ROOT}/mvnw" "${wrapper}/mvnw"
  printf 'distributionType=only-script\ndistributionUrl=%s\n' \
    "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${version}/apache-maven-${version}-bin.zip" \
    >"${wrapper}/.mvn/wrapper/maven-wrapper.properties"
  "${wrapper}/mvnw" -B -ntp \
    -Dinvoker.localRepositoryPath="${HOME}/.m2/it-repository" \
    -f "${REPO_ROOT}/jackson-transformer-maven-plugin/pom.xml" clean verify
  rm -rf "${wrapper}"
}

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
    run_its "${dir%/}"
  done
}

main "$@"
