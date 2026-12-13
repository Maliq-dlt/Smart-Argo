"""Release source policy checks. Device and compiled-artifact tests remain separate."""
from pathlib import Path
import plistlib
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "android/app/src"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def android_xml(name):
    # A release-specific resource replaces the main resource. The debug override is local only.
    release = SOURCE / "release/res/xml" / name
    return ET.parse(release if release.is_file() else SOURCE / "main/res/xml" / name).getroot()


class MobileTransportTests(unittest.TestCase):
    def test_android_account_data_stays_out_of_os_backup_and_device_transfer(self):
        app = ET.parse(SOURCE / "main/AndroidManifest.xml").getroot().find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.get(ANDROID + "allowBackup"), "false")
        self.assertEqual(app.get(ANDROID + "fullBackupContent"), "false")
        self.assertEqual(app.get(ANDROID + "dataExtractionRules"), "@xml/data_extraction_rules")
        rules = android_xml("data_extraction_rules.xml")
        for mode in ("cloud-backup", "device-transfer"):
            with self.subTest(mode=mode):
                excluded = {entry.get("domain") for entry in rules.findall(mode + "/exclude")
                            if entry.get("path") == "."}
                self.assertFalse({"root", "file", "database", "sharedpref", "external"} - excluded)

    def test_android_http_exception_is_limited_to_the_device_setup_address(self):
        app = ET.parse(SOURCE / "main/AndroidManifest.xml").getroot().find("application")
        self.assertIsNotNone(app)
        self.assertEqual(app.get(ANDROID + "usesCleartextTraffic"), "false")
        self.assertEqual(app.get(ANDROID + "networkSecurityConfig"), "@xml/network_security_config")
        policy = android_xml("network_security_config.xml")
        self.assertEqual(policy.find("base-config").get("cleartextTrafficPermitted"), "false")
        self.assertFalse(policy.findall(".//debug-overrides"))
        for group in policy.iter("domain-config"):
            if group.get("cleartextTrafficPermitted") == "false":
                continue
            for domain in group.findall("domain"):
                self.assertEqual((domain.text or "").strip(), "192.168.4.1")
                self.assertEqual(domain.get("includeSubdomains", "false"), "false")

    def test_ios_app_and_widget_keep_ats_for_public_services(self):
        for target in ("App", "Widgets"):
            with self.subTest(target=target):
                with (ROOT / "ios" / target / "Info.plist").open("rb") as stream:
                    ats = plistlib.load(stream).get("NSAppTransportSecurity", {})
                for key in ("NSAllowsArbitraryLoads", "NSAllowsArbitraryLoadsInWebContent",
                            "NSAllowsArbitraryLoadsForMedia"):
                    self.assertIs(ats.get(key, False), False)
                self.assertFalse(ats.get("NSExceptionDomains"))


if __name__ == "__main__":
    unittest.main()
