#!/usr/bin/env python3
"""
Công cụ tự động quét các Material Icons thực tế đang dùng trong dự án Compose Multiplatform
và trích xuất mã nguồn vector từ `material-icons-extended-*-sources.jar` trong Gradle cache.

Mục đích:
  Loại bỏ hoàn toàn dependency `compose.materialIconsExtended` (~18 MB Kotlin IR, ~10.000 icon)
  thay bằng `material-icons-core` (~346 KB) + chỉ giữ đúng vài chục/trăm icon app thực sự gọi,
  giúp giảm 50-65% thời gian biên dịch & gom link Kotlin/Native iOS (`linkReleaseFrameworkIosArm64`).

Cách chạy từ thư mục gốc dự án:
  1. Đảm bảo máy từng tải `material-icons-extended-*-sources.jar` trong `~/.gradle/caches`
     (hoặc chạy `./gradlew :composeApp:dependencies --configuration commonMainImplementation` trước khi gỡ dependency).
  2. Chạy:
     python docs/testflight-template/extract-used-icons.py --src composeApp/src --prefix App
"""

import argparse
import glob
import os
import re
import zipfile
from pathlib import Path

# Các icon đã có sẵn trong `material-icons-core` (không cần trích xuất lại để tránh trùng lặp)
CORE_FILLED_ICONS = {
    "AccountBox", "AccountCircle", "Add", "AddCircle", "ArrowBack", "ArrowDropDown",
    "ArrowForward", "Build", "Call", "Check", "CheckCircle", "Clear", "Close",
    "Create", "DateRange", "Delete", "Done", "Edit", "Email", "ExitToApp", "Face",
    "Favorite", "FavoriteBorder", "Home", "Info", "KeyboardArrowDown",
    "KeyboardArrowLeft", "KeyboardArrowRight", "KeyboardArrowUp", "List",
    "LocationOn", "Lock", "MailOutline", "Menu", "MoreVert", "Notifications",
    "Person", "Phone", "Place", "PlayArrow", "Refresh", "Search", "Send",
    "Settings", "Share", "ShoppingCart", "Star", "ThumbUp", "Warning",
}

CORE_AUTOMIRRORED_FILLED_ICONS = {
    "ArrowBack", "ArrowForward", "ExitToApp", "KeyboardArrowLeft",
    "KeyboardArrowRight", "List", "Send",
}


def find_sources_jar() -> Path:
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    pattern = str(gradle_home / "caches" / "**" / "material-icons-extended*-sources.jar")
    candidates = sorted(glob.glob(pattern, recursive=True))
    if not candidates:
        raise FileNotFoundError(
            f"Không tìm thấy material-icons-extended*-sources.jar trong {gradle_home}. "
            "Hãy tải sources jar về trước khi xóa compose.materialIconsExtended."
        )
    return Path(candidates[-1])


def scan_used_icons(src_root: Path):
    filled = set()
    automirrored = set()
    re_auto = re.compile(r"Icons\.AutoMirrored\.Filled\.([A-Z][A-Za-z0-9_]*)")
    re_filled = re.compile(r"Icons\.(?:Default|Filled)\.([A-Z][A-Za-z0-9_]*)")

    for kt_file in src_root.rglob("*.kt"):
        if "androidx/compose/material/icons" in kt_file.as_posix():
            continue
        content = kt_file.read_text(encoding="utf-8", errors="ignore")
        for m in re_auto.finditer(content):
            name = m.group(1)
            if name not in CORE_AUTOMIRRORED_FILLED_ICONS:
                automirrored.add(name)
        for m in re_filled.finditer(content):
            name = m.group(1)
            if name not in CORE_FILLED_ICONS:
                filled.add(name)

    return sorted(filled), sorted(automirrored)


def extract_icon_body(zf: zipfile.ZipFile, entry_path: str) -> str:
    raw = zf.read(entry_path).decode("utf-8")
    lines = []
    for line in raw.splitlines():
        if line.startswith("package ") or line.startswith("import "):
            continue
        lines.append(line)
    body = "\n".join(lines).strip()
    return body


def generate_bundle_file(out_path: Path, package_name: str, extra_imports: list[str], bodies: list[str]):
    out_path.parent.mkdirs() if hasattr(out_path.parent, "mkdirs") else out_path.parent.mkdir(parents=True, exist_ok=True)
    header = [
        "@file:Suppress(\"DEPRECATION\", \"UnusedReceiverParameter\")",
        f"package {package_name}",
        "",
        "import androidx.compose.material.icons.Icons",
        "import androidx.compose.material.icons.materialIcon",
        "import androidx.compose.material.icons.materialPath",
        "import androidx.compose.ui.graphics.vector.ImageVector",
        *extra_imports,
        "",
    ]
    out_path.write_text("\n".join(header) + "\n\n".join(bodies) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--src", default="composeApp/src", help="Thư mục nguồn cần quét")
    parser.add_argument("--prefix", default="App", help="Tiền tố tên file Kotlin sinh ra")
    args = parser.parse_args()

    src_root = Path(args.src)
    jar_path = find_sources_jar()
    print(f"📦 Đọc icon nguồn từ: {jar_path}")

    filled_names, auto_names = scan_used_icons(src_root)
    print(f"🔍 Phát hiện {len(filled_names)} Filled icons & {len(auto_names)} AutoMirrored.Filled icons ngoài gói core.")

    # Lưu ý: Khử trùng lặp theo tuple (is_automirrored, icon_name), KHÔNG khử theo dòng đầu tiên
    # vì nhiều icon bắt đầu bằng cùng dòng `@Deprecated(...)`.
    seen = set()
    filled_bodies = []
    auto_bodies = []

    with zipfile.ZipFile(jar_path, "r") as zf:
        entries = set(zf.namelist())

        for icon_name in filled_names:
            key = (False, icon_name)
            if key in seen:
                continue
            seen.add(key)
            entry = f"commonMain/androidx/compose/material/icons/filled/{icon_name}.kt"
            if entry not in entries:
                entry = f"androidx/compose/material/icons/filled/{icon_name}.kt"
            if entry in entries:
                filled_bodies.append(extract_icon_body(zf, entry))
            else:
                print(f"⚠️ Không tìm thấy Filled icon trong jar: {icon_name}")

        for icon_name in auto_names:
            key = (True, icon_name)
            if key in seen:
                continue
            seen.add(key)
            entry = f"commonMain/androidx/compose/material/icons/automirrored/filled/{icon_name}.kt"
            if entry not in entries:
                entry = f"androidx/compose/material/icons/automirrored/filled/{icon_name}.kt"
            if entry in entries:
                auto_bodies.append(extract_icon_body(zf, entry))
            else:
                print(f"⚠️ Không tìm thấy AutoMirrored icon trong jar: {icon_name}")

    if filled_bodies:
        out_filled = src_root / "commonMain/kotlin/androidx/compose/material/icons/filled" / f"{args.prefix}ExtendedFilledIcons.kt"
        generate_bundle_file(out_filled, "androidx.compose.material.icons.filled", [], filled_bodies)
        print(f"✅ Đã tạo: {out_filled} ({len(filled_bodies)} icons)")

    if auto_bodies:
        out_auto = src_root / "commonMain/kotlin/androidx/compose/material/icons/automirrored/filled" / f"{args.prefix}ExtendedAutoMirroredIcons.kt"
        generate_bundle_file(out_auto, "androidx.compose.material.icons.automirrored.filled", [], auto_bodies)
        print(f"✅ Đã tạo: {out_auto} ({len(auto_bodies)} icons)")


if __name__ == "__main__":
    main()
