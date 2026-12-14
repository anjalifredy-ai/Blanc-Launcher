#!/usr/bin/env python3
"""Builds the Starling engine (github.com/JuanLuci/starling, MIT) and stages it for the Blanc APK.

Runs in CI before Gradle. It never touches Starling's own repo: it clones it, builds the Rust
library and the two small native launchers with Starling's own build_apk.py helpers, and copies
everything Blanc's APK needs into app_pojavlauncher/src/starling/ (jniLibs, assets, java, res).
It also adds Starling's activities to Blanc's AndroidManifest.xml in the CI working copy only.
If anything fails the script exits non-zero and the workflow carries on without Starling.
"""
import os, re, shutil, subprocess, sys
from pathlib import Path

REF = os.environ.get("STARLING_REF", "v0.8.0")
REPO = "https://github.com/JuanLuci/starling.git"
PROFILE = os.environ.get("STARLING_PROFILE", "fast")
ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app_pojavlauncher"
STAGE = APP / "src" / "starling"
WORK = Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "starling-src"

def sh(*a, **k):
    print("+", " ".join(map(str, a)), flush=True)
    subprocess.run([str(x) for x in a], check=True, **k)

def main():
    shutil.rmtree(WORK, ignore_errors=True)
    sh("git", "clone", "--depth", "1", "--branch", REF, REPO, WORK)
    sys.path.insert(0, str(WORK / "packaging" / "android"))
    import build_apk as b  # Starling's own build script

    sdk = b.sdk_dir()
    ndk = sdk / "ndk" / b.NDK
    if not ndk.exists():
        sh(sdk / "cmdline-tools" / "latest" / "bin" / "sdkmanager", f"ndk;{b.NDK}")
    out = WORK / "target" / "android"
    out.mkdir(parents=True, exist_ok=True)
    if not (WORK / "packaging" / "lowbudget" / "pack").exists():
        sh("python3", WORK / "packaging" / "lowbudget" / "make.py", cwd=WORK)

    b.build_library(PROFILE, ndk, sdk)
    built = WORK / "target" / b.TRIPLE / PROFILE / f"lib{b.LIBRARY}.so"
    lib = out / f"lib{b.LIBRARY}.so"
    sh(b.ndk_tool(ndk, "llvm-strip"), "--strip-unneeded", "-o", lib, built)
    libs = b.build_launchers(ndk, out)
    libs[lib.name] = lib
    assets = b.assets(out)

    shutil.rmtree(STAGE, ignore_errors=True)
    jni = STAGE / "jniLibs" / b.ABI
    jni.mkdir(parents=True)
    for name, path in libs.items():
        shutil.copyfile(path, jni / name)
    shutil.copytree(assets, STAGE / "assets")
    shutil.copytree(b.HERE / "java", STAGE / "java")
    shutil.copytree(b.HERE / "res", STAGE / "res")

    # Blanc already owns "<package>.updates" (its own updater); Starling's gets another name.
    for f in (STAGE / "java").rglob("*.java"):
        t = f.read_text(encoding="utf-8")
        n = t.replace('".updates"', '".starling_updates"')
        if n != t:
            f.write_text(n, encoding="utf-8")
            print("renamed updates authority in", f.name)

    manifest = APP / "src" / "main" / "AndroidManifest.xml"
    m = manifest.read_text(encoding="utf-8")
    if "io.github.juanluci.starling" not in m:
        perms = ""
        for p in ("MANAGE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"):
            if f"android.permission.{p}" not in m:
                perms += f'    <uses-permission android:name="android.permission.{p}" />\n'
        perms += '    <uses-feature android:name="android.hardware.vulkan.version" android:version="0x400003" android:required="false" />\n'
        block = """
        <!-- Starling (Rust edition), staged by scripts/build_starling.py -->
        <activity android:name="io.github.juanluci.starling.LauncherActivity" android:exported="false"
            android:process=":starling_launcher" android:excludeFromRecents="true" android:noHistory="true"
            android:theme="@android:style/Theme.Translucent.NoTitleBar" />
        <activity android:name="io.github.juanluci.starling.StarlingActivity" android:exported="false"
            android:process=":starling" android:launchMode="singleTask" android:screenOrientation="sensorLandscape"
            android:resizeableActivity="false" android:theme="@style/Starling.Game"
            android:configChanges="mcc|mnc|locale|touchscreen|keyboard|keyboardHidden|navigation|screenLayout|fontScale|uiMode|orientation|density|screenSize|smallestScreenSize|layoutDirection|colorMode|fontWeightAdjustment|grammaticalGender">
            <meta-data android:name="android.app.lib_name" android:value="horizon_android" />
            <meta-data android:name="android.app.func_name" android:value="starling_on_create" />
        </activity>
        <service android:name="io.github.juanluci.starling.WorkService" android:exported="false"
            android:process=":starling" android:foregroundServiceType="dataSync" />
        <provider android:name="io.github.juanluci.starling.UpdateProvider"
            android:authorities="${applicationId}.starling_updates" android:exported="false"
            android:process=":starling" android:grantUriPermissions="true" />
"""
        m = re.sub(r"(<application\b)", perms + r"\1", m, count=1) if False else m.replace("<application", perms + "    <application", 1)
        m = m.replace("</application>", block + "    </application>", 1)
        manifest.write_text(m, encoding="utf-8")
    print("Starling staged:", sorted(p.name for p in jni.iterdir()))

if __name__ == "__main__":
    main()
