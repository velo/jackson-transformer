#!/bin/bash
#
# Runs the Maven plugin and extension invoker ITs on the Maven of a
# ci/maven-*/Dockerfile image, after the reactor is installed with ./mvnw.

set -euo pipefail

REPO_ROOT="$(realpath "$(dirname "${BASH_SOURCE[0]}")/..")"
readonly REPO_ROOT

usage() {
  cat <<EOF
Usage: $(basename "$0") MAVEN_DIR...

Runs the invoker ITs of jackson-transformer-maven-plugin with the Maven of
each image named by MAVEN_DIR/Dockerfile, e.g. ci/maven-3.9 ci/maven-4.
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
  err "running ITs on ${image%@*}"
  docker run --rm --user "$(id -u):$(id -g)" \
    -v "${HOME}/.m2/repository:/var/maven/repository" \
    -v "${REPO_ROOT}:${REPO_ROOT}" \
    "${image}" \
    mvn -B -ntp -Duser.home=/var/maven \
    -Dmaven.repo.local=/var/maven/repository \
    -f "${REPO_ROOT}/jackson-transformer-maven-plugin/pom.xml" clean verify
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
