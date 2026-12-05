#!/usr/bin/env bash
#
# Build helper for the spring-boot-template multi-module project.
#
# Why this script exists:
#   The project targets Java 17 but must be *built* with JDK 21. The Lombok
#   version managed by Spring Boot 3.2.5 (1.18.32) does not support the javac
#   internals of JDK 23+, and fails with:
#       Fatal error compiling: java.lang.ExceptionInInitializerError:
#       com.sun.tools.javac.code.TypeTag :: UNKNOWN
#
# Usage:
#   ./build.sh              # clean install + run all tests
#   ./build.sh package      # clean package (skip tests)
#   ./build.sh test         # run tests only
#   ./build.sh run          # run the app (dev profile)
#
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

# --- Locate a JDK 21 --------------------------------------------------------
find_jdk21() {
    local candidates=(
        "${JAVA_HOME_21:-}"
        "$HOME/.local/opt/jdk21"
        "$HOME/dev_tools/jdks/openjdk-21"
        "/usr/lib/jvm/temurin-21-jdk-amd64"
        "/usr/lib/jvm/java-21-openjdk-amd64"
    )
    for c in "${candidates[@]}"; do
        [ -n "$c" ] && [ -x "$c/bin/javac" ] && { echo "$c"; return 0; }
    done
    # Fall back to any JDK that reports version 21
    local d
    for d in "$HOME"/dev_tools/jdks/* "$HOME"/.local/opt/jdk* /usr/lib/jvm/*; do
        [ -x "$d/bin/javac" ] || continue
        if "$d/bin/javac" -version 2>&1 | grep -qE '^javac 21\.'; then
            echo "$d"; return 0
        fi
    done
    return 1
}

if ! JAVA_21="$(find_jdk21)"; then
    echo "ERROR: no JDK 21 found." >&2
    echo "  Set JAVA_HOME_21=/path/to/jdk21 or install Temurin 21." >&2
    exit 1
fi

export JAVA_HOME="$JAVA_21"
export PATH="$JAVA_HOME/bin:$PATH"

# --- Locate Maven ------------------------------------------------------------
if command -v mvn >/dev/null 2>&1; then
    MVN=mvn
elif [ -x "$HOME/.local/opt/maven/bin/mvn" ]; then
    MVN="$HOME/.local/opt/maven/bin/mvn"
else
    echo "ERROR: maven not found (expected 'mvn' on PATH or ~/.local/opt/maven)." >&2
    exit 1
fi

echo "==> JAVA_HOME = $JAVA_HOME"
"$JAVA_HOME/bin/java" -version 2>&1 | head -1
echo "==> Maven     = $MVN"
echo

GOAL="${1:-install}"
shift || true

case "$GOAL" in
    install)
        exec "$MVN" clean install "$@"
        ;;
    package)
        exec "$MVN" clean package -DskipTests "$@"
        ;;
    test)
        exec "$MVN" test "$@"
        ;;
    run)
        exec "$MVN" -pl spring-boot-template-app spring-boot:run \
            -Dspring-boot.run.profiles=dev "$@"
        ;;
    *)
        echo "Unknown goal: $GOAL" >&2
        echo "Usage: $0 [install|package|test|run]" >&2
        exit 2
        ;;
esac
