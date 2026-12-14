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


def manifest_parts(src, blanc):
    """Permissions and the <application> children of Starling's manifest, ready for Blanc's."""
    perms = ""
    for line in re.findall(r"    <uses-(?:permission|feature)\b[^>]*/>", src):
        key = re.search(r'android:name="([^"]+)"', line).group(1)
        if f'"{key}"' not in blanc:
            perms += line.replace('android:required="true"', 'android:required="false"') + "\n"
    inner = src.split("extractNativeLibs=\"true\">", 1)[1].rsplit("</application>", 1)[0]
    inner = re.sub(r"<activity-alias.*?</activity-alias>", "", inner, flags=re.S)       # no second home icon
    def launcher(mo):                                                                   # no zip/.starling intent filters
        return re.sub(r"<intent-filter>.*?</intent-filter>", "", mo.group(0), flags=re.S)
    inner = re.sub(r'<activity\s+android:name="io\.github\.juanluci\.starling\.LauncherActivity".*?</activity>', launcher, inner, flags=re.S)
    inner = re.sub(r'android:process=":(\w+)"', r'android:process=":starling_\1"', inner)
    inner = inner.replace("@APPLICATION_ID@.updates", "${applicationId}.starling_updates") \
                 .replace("@APPLICATION_ID@.documents", "${applicationId}.starling_documents") \
                 .replace("@APPLICATION_ID@", "${applicationId}")
    # the game ends its process with its activity: give it, and the work service, one of their own
    for name in ("GameActivity", "WorkService"):
        inner = re.sub(r'(android:name="io\.github\.juanluci\.starling\.%s")(?![^>]*android:process)' % name,
                       r'\1 android:process=":starling"', inner)
    return perms, inner + "\n"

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
        n = t.replace('".updates"', '".starling_updates"').replace('".documents"', '".starling_documents"')
        if n != t:
            f.write_text(n, encoding="utf-8")
            print("renamed updates authority in", f.name)

    manifest = APP / "src" / "main" / "AndroidManifest.xml"
    m = manifest.read_text(encoding="utf-8")
    if "io.github.juanluci.starling" not in m:
        perms, block = manifest_parts((b.HERE / "AndroidManifest.xml").read_text(encoding="utf-8"), m)
        m = m.replace("<application", perms + "    <application", 1)
        m = m.replace("</application>", block + "    </application>", 1)
        manifest.write_text(m, encoding="utf-8")

    # Starling's colours (build_apk.py makes them from its theme at build time) and the R import:
    # its Java names R unqualified, Blanc's own R holds the merged resources.
    theme = (WORK / "crates/horizon-theme/src/lib.rs").read_text(encoding="utf-8")
    dark = theme.split("pub const DARK: Palette = Palette {", 1)[1].split("};", 1)[0]
    colors = dict(re.findall(r"(\w+): 0x([0-9a-fA-F]{6})", dark))
    entries = "\n".join(f'<color name="starling_{n}">#{colors[n]}</color>' for n in ("page", "rule", "ink", "ink_soft", "accent", "on_accent"))
    (STAGE / "res" / "values" / "starling-colors.xml").write_text(f"<resources>\n{entries}\n</resources>\n", encoding="utf-8")
    shutil.rmtree(STAGE / "res" / "xml", ignore_errors=True)
    for f in (STAGE / "java").rglob("*.java"):
        t = f.read_text(encoding="utf-8")
        if re.search(r"(?<![\w.])R\.(color|string|style|id|drawable|xml|mipmap|layout)\b", t) and "import net.kdt.pojavlaunch.R;" not in t:
            t = re.sub(r"(package [\w.]+;)", r"\1\nimport net.kdt.pojavlaunch.R;", t, count=1)
            f.write_text(t, encoding="utf-8")
    print("Starling staged:", sorted(p.name for p in jni.iterdir()))

if __name__ == "__main__":
    main()
