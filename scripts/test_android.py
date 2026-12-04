"""Run existing instrumentation on an explicitly selected isolated device."""
from pathlib import Path
import json
import re
from qa_runtime import AndroidQa, PACKAGE

qa = AndroidQa('instrumentation')
qa.install(qa.args.apk)
qa.install(qa.args.test_apk, test=True)
options = []
if qa.args.test_class:
    options += ['-e', 'class', qa.args.test_class]
if qa.args.v12_backup:
    source = qa.args.v12_backup.resolve()
    if not source.is_file():
        raise FileNotFoundError(source)
    destination = f'/sdcard/Android/data/{PACKAGE}/files/v12-import-test.zip'
    qa.run('shell', 'mkdir', '-p', str(Path(destination).parent).replace('\\', '/'))
    qa.run('push', str(source), destination)
    options += ['-e', 'v12BackupPath', destination]
if qa.args.v13_backup:
    source = qa.args.v13_backup.resolve()
    if not source.is_file(): raise FileNotFoundError(source)
    destination = f'/sdcard/Android/data/{PACKAGE}/files/v13-import-test.zip'
    qa.run('shell', 'mkdir', '-p', str(Path(destination).parent).replace('\\', '/'))
    qa.run('push', str(source), destination)
    options += ['-e', 'v13BackupPath', destination]
output = qa.run('shell', 'am', 'instrument' , '-w', '-r', *options,
                PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner', timeout=1800)
qa.output.joinpath('instrumentation.log').write_bytes(output)
text = output.decode('utf-8', errors='replace')
matched = re.search(r'OK \((\d+) tests?\)', text)
if not matched or 'FAILURES!!!' in text:
    raise RuntimeError(text[-6000:])
skipped = len(re.findall(r'INSTRUMENTATION_STATUS_CODE: -[34]\b', text))
qa.output.joinpath('result.json').write_text(json.dumps({'result': 'PASS', 'tests': int(matched.group(1)),
    'skipped': skipped, 'passed': int(matched.group(1)) - skipped,
    'privateFixtureProvided': bool(qa.args.v12_backup or qa.args.v13_backup), 'package': PACKAGE}, indent=2), encoding='utf-8')
print(text[-300:])
