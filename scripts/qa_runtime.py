"""Explicit-device QA helpers; accepts isolated APKs only and never uses personal keys."""
from pathlib import Path
import argparse
import os
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent.parent
PACKAGE = 'com.yiqiu.subjectivequiz.qa'
VERSION = re.search(r'versionName\s*=\s*"([^"]+)"', (ROOT / 'android/app/build.gradle.kts').read_text(encoding='utf-8')).group(1)


class AndroidQa:
    def __init__(self, purpose):
        parser = argparse.ArgumentParser(description=f'Isolated Android {purpose} verification')
        parser.add_argument('--serial', required=True, help='Dedicated emulator/device serial')
        parser.add_argument('--adb-port', default='5037')
        parser.add_argument('--sdk', default=os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT'))
        parser.add_argument('--apk', type=Path, default=ROOT / f'.artifacts/qa/{VERSION}/app-qa.apk')
        parser.add_argument('--test-apk', type=Path, default=ROOT / f'.artifacts/qa/{VERSION}/app-qa-test.apk')
        parser.add_argument('--output', type=Path, default=ROOT / '.artifacts/verification' / purpose)
        parser.add_argument('--class', dest='test_class')
        parser.add_argument('--v13-backup', type=Path, help='Converted v13 private backup for import acceptance')
        parser.add_argument('--v12-backup', type=Path, help='Optional converted v12 private backup for the import acceptance test')
        self.args = parser.parse_args()
        os.chdir(ROOT)
        self.sdk = Path(self.args.sdk).resolve() if self.args.sdk else None
        found = str(self.sdk / 'platform-tools/adb.exe') if self.sdk and os.name == 'nt' else str(self.sdk / 'platform-tools/adb') if self.sdk else shutil.which('adb')
        if not found or not Path(found).is_file():
            parser.error('Set ANDROID_HOME or pass --sdk with a valid Android SDK')
        self.base = [found, '-P', self.args.adb_port, '-s', self.args.serial]
        self.output = self.args.output.resolve()
        self.output.mkdir(parents=True, exist_ok=True)

    def run(self, *args, data=None, timeout=240):
        return subprocess.run(self.base + list(args), input=data, stdout=subprocess.PIPE,
                              stderr=subprocess.PIPE, check=True, timeout=timeout).stdout

    def install(self, apk, *, test=False, downgrade=False):
        apk = Path(apk).resolve()
        if not apk.is_file():
            raise FileNotFoundError(apk)
        if self.sdk is None:
            raise ValueError('SDK path is required for package verification')
        candidates = sorted((self.sdk / 'build-tools').glob('*/aapt.exe' if os.name == 'nt' else '*/aapt'), reverse=True)
        if not candidates:
            raise FileNotFoundError('Install Android build-tools to verify the APK package')
        info = subprocess.run([str(candidates[0]), 'dump', 'badging', apk.name], cwd=apk.parent,
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True).stdout.decode('utf-8', errors='replace')
        match = re.search(r"package: name='([^']+)'", info)
        expected = PACKAGE + '.test' if test else PACKAGE
        if not match or match.group(1) != expected:
            raise ValueError(f'Refusing APK outside isolated package {expected}')
        return self.run('install', '-r', *(['-d'] if downgrade else []), str(apk))
