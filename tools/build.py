#!/usr/bin/env python3
"""Build and verify a local debug APK with Python, a JDK and Android SDK tools."""

import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main"
BUILD = ROOT / "app/build"
OUTPUT = BUILD / "outputs/apk/offline/ryukzak-debug.apk"


def run(*arguments):
    subprocess.run([str(value) for value in arguments], check=True)


def find_sdk():
    for variable in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(variable):
            return Path(os.environ[variable]).expanduser()
    candidates = [
        Path.home() / "Library/Android/sdk",
        Path.home() / "Android/Sdk",
        Path.home() / "AppData/Local/Android/Sdk",
    ]
    for candidate in candidates:
        if (candidate / "build-tools").is_dir():
            return candidate
    raise SystemExit("Android SDK not found. Set ANDROID_HOME to its directory.")


def java_bin():
    if os.environ.get("JAVA_HOME"):
        return Path(os.environ["JAVA_HOME"]).expanduser() / "bin"
    studio_jbr = Path("/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin")
    if studio_jbr.is_dir():
        return studio_jbr
    compiler = shutil.which("javac")
    if compiler:
        return Path(compiler).resolve().parent
    raise SystemExit("Set JAVA_HOME to a JDK 17+ or Android Studio's JBR.")


def executable(directory, name):
    path = directory / (name + ".exe" if os.name == "nt" else name)
    if not path.is_file():
        raise SystemExit(f"Required executable missing: {path}")
    return path


def debug_key(keytool):
    directory = ROOT / ".local"
    directory.mkdir(exist_ok=True, mode=0o700)
    key = directory / "debug.p12"
    if not key.exists():
        # Publish only a complete key; parallel builds can then use the same identity.
        with tempfile.TemporaryDirectory(dir=directory) as tmp:
            new_key = Path(tmp) / "new.p12"
            run(keytool, "-genkeypair", "-noprompt", "-storetype", "PKCS12",
                "-keystore", new_key, "-storepass", "android", "-alias", "androiddebugkey",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
                "-dname", "CN=Android Debug,O=Ryukzak,C=XX")
            new_key.chmod(0o600)
            try:
                os.link(new_key, key)
            except FileExistsError:
                pass
    return key


def build():
    config = dict(line.split("=", 1) for line in
                  (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines()
                  if line.strip() and not line.startswith("#"))
    sdk = find_sdk()
    tools = sdk / "build-tools" / config["appBuildTools"]
    platform = "android-" + config["appCompileSdk"]
    android = sdk / "platforms" / (platform + ".0") / "android.jar"
    if not android.is_file():
        android = sdk / "platforms" / platform / "android.jar"
    if not android.is_file():
        raise SystemExit(f"Install platform {platform} in {sdk}.")
    aapt = executable(tools, "aapt2")
    align = executable(tools, "zipalign")
    jdk = java_bin()
    javac, java, keytool = (executable(jdk, name) for name in ("javac", "java", "keytool"))
    signer = (java, "--enable-native-access=ALL-UNNAMED", "-jar", tools / "lib/apksigner.jar")
    sources = sorted((MAIN / "java").rglob("*.java"))
    entrypoint = MAIN / "java" / Path(*config["appPackage"].split(".")) / "MainActivity.java"
    if entrypoint not in sources:
        raise SystemExit(f"Missing launcher activity: {entrypoint}")

    BUILD.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="offline-", dir=BUILD) as scratch:
        work = Path(scratch)
        classes = work / "classes"
        classes.mkdir()
        generated = work / "generated"
        generated.mkdir()
        # Gradle normally adds applicationId to the source manifest before invoking AAPT2.
        manifest = (MAIN / "AndroidManifest.xml").read_text(encoding="utf-8")
        manifest = manifest.replace("<manifest ", f'<manifest package="{config["appPackage"]}" ', 1)
        (work / "AndroidManifest.xml").write_text(manifest, encoding="utf-8")

        run(aapt, "compile", "--dir", MAIN / "res", "-o", work / "resources.zip")
        unsigned = work / "unsigned.apk"
        run(aapt, "link", "-o", unsigned, "-I", android, "--manifest", work / "AndroidManifest.xml",
            "--java", generated, "--min-sdk-version", config["appMinSdk"],
            "--target-sdk-version", config["appTargetSdk"], "--version-code", config["appVersionCode"],
            "--version-name", config["appVersionName"], "--debug-mode", work / "resources.zip")

        boot = os.pathsep.join(map(str, (android, tools / "core-lambda-stubs.jar")))
        run(javac, "-source", "8", "-target", "8", "-Xlint:-options", "-encoding", "UTF-8",
            "-bootclasspath", boot, "-g", "-d", classes, *sources, *sorted(generated.rglob("*.java")))
        class_jar = work / "classes.jar"
        with zipfile.ZipFile(class_jar, "w") as archive:
            for path in sorted(classes.rglob("*.class")):
                archive.write(path, path.relative_to(classes))
        dex_dir = work / "dex"
        dex_dir.mkdir()
        run(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8", "--debug",
            "--min-api", config["appMinSdk"], "--lib", android, "--output", dex_dir, class_jar)
        with zipfile.ZipFile(unsigned, "a") as archive:
            for dex in sorted(dex_dir.glob("*.dex")):
                archive.writestr(zipfile.ZipInfo(dex.name), dex.read_bytes(), zipfile.ZIP_STORED)

        aligned = work / "aligned.apk"
        signed = work / "signed.apk"
        run(align, "-f", "4", unsigned, aligned)
        run(*signer, "sign", "--ks", debug_key(keytool), "--ks-key-alias",
            "androiddebugkey", "--ks-pass", "pass:android", "--v4-signing-enabled", "false",
            "--out", signed, aligned)
        run(align, "-c", "4", signed)
        run(*signer, "verify", "--verbose", signed)
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        os.replace(signed, OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    try:
        build()
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
