#!/usr/bin/env python3
"""Injects Portal Web YBS `app_config.json` into `android-template` safely before Gradle compile."""

from __future__ import annotations

import base64
import json
import sys
import xml.sax.saxutils as xml_esc
from pathlib import Path


def _write_text(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


def _safe_prop_val(val: str) -> str:
    return str(val or "").replace("\r", "").replace("\n", "").strip()


def apply_config(config_path: Path, template_root: Path) -> None:
    data = json.loads(config_path.read_text(encoding="utf-8"))
    app_dir = template_root / "app"
    res_dir = app_dir / "src" / "main" / "res"
    assets_dir = app_dir / "src" / "main" / "assets"

    app_name = str(data.get("app_name") or "AndroidKu")
    package_id = str(data.get("package_id") or "id.websiteku.androidku")
    version_name = str(data.get("version_name") or "1.0.0")
    version_code = max(1, int(data.get("version_code") or 1))
    theme_color = str(data.get("theme_color") or "#0f172a")
    accent_color = str(data.get("accent_color") or "#2563eb")
    splash_bg = str(data.get("splash_bg_color") or "#ffffff")

    # 1. app/ybs_app.properties read by build.gradle.kts
    _write_text(
        app_dir / "ybs_app.properties",
        "\n".join([
            f"APP_ID={_safe_prop_val(package_id)}",
            f"VERSION_CODE={version_code}",
            f"VERSION_NAME={_safe_prop_val(version_name)}",
        ]) + "\n",
    )

    # 2. strings.xml & colors.xml
    _write_text(
        res_dir / "values" / "strings.xml",
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<resources>\n"
        f'    <string name="app_name">{xml_esc.escape(app_name)}</string>\n'
        "</resources>\n",
    )
    _write_text(
        res_dir / "values" / "colors.xml",
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<resources>\n"
        f'    <color name="ybs_theme_color">{xml_esc.escape(theme_color)}</color>\n'
        f'    <color name="ybs_accent_color">{xml_esc.escape(accent_color)}</color>\n'
        f'    <color name="ybs_splash_bg">{xml_esc.escape(splash_bg)}</color>\n'
        "</resources>\n",
    )

    # 3. Runtime config in res/raw/ybs_config.json (strip secrets before embedding into APK)
    runtime_cfg = {
        "project_slug": data.get("project_slug") or "",
        "app_name": app_name,
        "package_id": package_id,
        "target_url": data.get("target_url") or "https://websiteku.id",
        "version_name": version_name,
        "version_code": version_code,
        "theme_color": theme_color,
        "accent_color": accent_color,
        "splash_bg_color": splash_bg,
        "orientation": data.get("orientation") or "portrait",
        "remote_config_url": data.get("remote_config_url") or "",
        "modules": data.get("modules") or {},
        "security": data.get("security") or {},
    }
    _write_text(res_dir / "raw" / "ybs_config.json", json.dumps(runtime_cfg, indent=2, ensure_ascii=False) + "\n")

    # 4. Custom Offline HTML if provided
    offline_html = str(data.get("offline_html") or "").strip()
    if offline_html:
        _write_text(assets_dir / "offline.html", offline_html)

    # 5. Optional App Icon PNG override
    icon_b64 = str(data.get("app_icon_b64") or "").strip()
    if icon_b64:
        raw_icon = base64.b64decode(icon_b64)
        for density in ("mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi"):
            target = res_dir / density / "ic_launcher.png"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(raw_icon)
        anydpi_xml = res_dir / "mipmap-anydpi-v26" / "ic_launcher.xml"
        if anydpi_xml.exists():
            anydpi_xml.unlink()

    # 6. Optional Splash Logo
    splash_b64 = str(data.get("splash_logo_b64") or "").strip()
    if splash_b64:
        splash_target = res_dir / "drawable-nodpi" / "splash_logo.png"
        splash_target.parent.mkdir(parents=True, exist_ok=True)
        splash_target.write_bytes(base64.b64decode(splash_b64))

    # 7. Optional Firebase google-services.json
    gs_b64 = str(data.get("google_services_b64") or "").strip()
    if gs_b64:
        (app_dir / "google-services.json").write_bytes(base64.b64decode(gs_b64))

    # 8. Optional Release Keystore
    ks = data.get("keystore")
    if isinstance(ks, dict) and ks.get("keystore_b64"):
        ks_path = template_root / "keystore" / "release.p12"
        ks_path.parent.mkdir(parents=True, exist_ok=True)
        ks_path.write_bytes(base64.b64decode(str(ks["keystore_b64"])))
        _write_text(
            template_root / "keystore.properties",
            "\n".join([
                "storeFile=keystore/release.p12",
                f"storePassword={_safe_prop_val(str(ks.get('store_pass') or ''))}",
                f"keyAlias={_safe_prop_val(str(ks.get('alias') or 'release'))}",
                f"keyPassword={_safe_prop_val(str(ks.get('key_pass') or ''))}",
            ]) + "\n",
        )


def main() -> int:
    if len(sys.argv) < 2:
        print("Usage: apply_config.py <app_config.json> [template_root]", file=sys.stderr)
        return 1
    cfg = Path(sys.argv[1]).resolve()
    root = Path(sys.argv[2]).resolve() if len(sys.argv) >= 3 else Path(__file__).resolve().parent.parent
    apply_config(cfg, root)
    print(f"Applied config from {cfg} to {root}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
