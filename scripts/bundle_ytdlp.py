"""Bundle a newer yt-dlp than the one inside yt-dlp-android.

The library ships yt-dlp as compiled .pyc files in assets/chaquopy/requirements-common.imy and
cannot update it at runtime. App assets override library assets with the same path, so this
writes a copy of that archive with the given yt-dlp wheel swapped in (plus a build.json with
its new hash) to app/src/main/assets/chaquopy/.

Must run under the Python version the library embeds (3.13 for yt-dlp-android 2.0.2), because
.pyc files only load on the version that compiled them:

    uv python install 3.13
    pip download --no-deps --only-binary :all: -d /tmp/w yt-dlp
    $(uv python find 3.13) scripts/bundle_ytdlp.py /tmp/w/yt_dlp-*.whl

Rerun after bumping ytdlpAndroid in gradle/libs.versions.toml: the override hides the
library's own archive and build.json.
"""
import glob
import hashlib
import io
import json
import os
import re
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app/src/main/assets/chaquopy")
EPOCH = (1980, 2, 1, 0, 0, 0)  # same fixed timestamp the library uses: reproducible output


def library_aar():
    version = re.search(r'ytdlpAndroid\s*=\s*"([^"]+)"', open(os.path.join(ROOT, "gradle/libs.versions.toml")).read())[1]
    pattern = os.path.expanduser(
        f"~/.gradle/caches/modules-2/files-2.1/dev.ffmpegkit-maintained/yt-dlp-android/{version}/*/yt-dlp-android-{version}.aar"
    )
    found = glob.glob(pattern)
    if not found:
        sys.exit(f"yt-dlp-android {version} not in the Gradle cache; run ./gradlew assembleDebug once first")
    return found[0]


def compile_pyc(source, path):
    import importlib._bootstrap_external as ext

    code = compile(source, path, "exec", dont_inherit=True)
    return bytes(ext._code_to_timestamp_pyc(code, 0, len(source)))  # flags 0, like the library's own


def main(wheel):
    with zipfile.ZipFile(library_aar()) as aar:
        lib_python = json.loads(aar.read("assets/chaquopy/build.json"))
        old = zipfile.ZipFile(io.BytesIO(aar.read("assets/chaquopy/requirements-common.imy")))
        build_json = aar.read("assets/chaquopy/build.json")
        old_pyc = old.read("yt_dlp/version.pyc")
    if old_pyc[:4] != compile_pyc(b"", "x")[:4]:
        sys.exit(f"Run this with the library's Python version (pyc magic {old_pyc[:2].hex()}), not {sys.version.split()[0]}")

    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as new, zipfile.ZipFile(wheel) as whl:
        def put(name, data):
            new.writestr(zipfile.ZipInfo(name, EPOCH), data, zipfile.ZIP_DEFLATED)

        for info in old.infolist():  # keep everything that isn't yt-dlp (certifi)
            if not info.filename.startswith("yt_dlp"):
                put(info.filename, old.read(info))
        for info in whl.infolist():
            name = info.filename
            if info.is_dir() or not name.startswith("yt_dlp"):
                continue
            data = whl.read(info)
            if name.endswith(".py"):
                put(name + "c", compile_pyc(data, name))
            elif name.endswith("dist-info/RECORD"):
                continue  # lists .py hashes that no longer match
            else:
                put(name, data)
    data = buf.getvalue()

    lib_python["assets"]["requirements-common.imy"] = hashlib.sha1(data).hexdigest()
    os.makedirs(OUT, exist_ok=True)
    open(os.path.join(OUT, "requirements-common.imy"), "wb").write(data)
    indent = 4 if b'\n    "' in build_json else None
    open(os.path.join(OUT, "build.json"), "w").write(json.dumps(lib_python, indent=indent))
    version = re.search(r"yt_dlp-([^-]+)-", os.path.basename(wheel))[1]
    print(f"Bundled yt-dlp {version}: {len(data) // 1024} KiB -> {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
