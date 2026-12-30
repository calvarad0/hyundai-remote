# Source this file to use the toolchain kept inside the project: . ./env.sh
_root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export JAVA_HOME="$_root/.toolchain/jdk"
export ANDROID_HOME="$_root/.toolchain/sdk"
export GRADLE_USER_HOME="$_root/.toolchain/gradle-home"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
unset _root
