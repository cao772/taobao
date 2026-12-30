import subprocess as sp,os,tempfile,shutil
from pathlib import Path
with tempfile.TemporaryDirectory(prefix='饭比比 mock ') as t:
 d=Path(t)
 sdk=d/'Android SDK';jdk=d/'Java Home';app=d/'app';exo=d/'bin'
 def file(p,body='',tool=False):
  p.parent.mkdir(parents=True,exist_ok=True)
  p.write_text(('#!/bin/bash\n' if tool else '')+body)
  if tool:p.chmod(0o755)
 file(jdk/'bin/java','echo "java.specification.version = 21"',1)
 file(jdk/'bin/javac','exit 0',1)
 file(sdk/'platforms/android-35/android.jar')
 file(sdk/'build-tools/35.0.0/aapt2','exit 0',1)
 file(app/'src/main/assets/index.html','<head></head>')
 file(sdk/'platform-tools/adb','''case "$1" in
 devices) echo 'List of devices attached'; printf '%s\\n' "$FAKE_DEVICES";;
 -d) echo "$FAKE_USB";;
 -s) printf '%s' "$*" > "$HOME/installed";;
 *) exit 21;;
esac
''',1)
 file(exo/'gradle','''if [ "$1" = --version ]; then echo 'Gradle 8.10.2'; exit; fi
 mkdir -p app/build/outputs/apk/debug
 echo mock > app/build/outputs/apk/debug/app-debug.apk
''',1)
 shutil.copy(Path(__file__).resolve().parents[1]/'android-mac.sh',d)
 env=dict(os.environ,HOME=t,JAVA_HOME=str(jdk),ANDROID_HOME=str(sdk),PATH=f'{exo}:/usr/bin:/bin')
 def run(mode,devices='',usb='',code=0,installs=False):
  r=sp.run(['bash','android-mac.sh',mode],cwd=d,env=dict(env,FAKE_DEVICES=devices,FAKE_USB=usb),capture_output=True,text=True)
  assert r.returncode==code and (d/'installed').exists()==installs,(r.stdout,r.stderr)
  if installs: assert (d/'installed').read_text().startswith('-s A1 install -r ')
  print('OK',mode,repr(devices),repr(usb),code)
 run('check')
 run('build')
 run('install',code=1)
 run('install','A1 unauthorized',code=1)
 run('install','A1 offline',code=1)
 run('install','A1 device\nA2 device','A1',1)
 run('install','emulator-5554 device','emulator-5554',1)
 run('install','192.168.1.3:5555 device','192.168.1.3:5555',1)
 run('install','A1 device','A2',1)
 run('install','A1 device','A1',0,True)
