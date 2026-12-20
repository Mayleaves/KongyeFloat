"""Build an isolated fixture from generated ads and local public sample images."""
from pathlib import Path
import os,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[1]
SDK=Path(os.environ.get('ANDROID_HOME',r'D:\Program\Android\Sdk'))
JDK=Path(os.environ.get('JAVA_HOME',r'D:\Program\Android\Android Studio\jbr'))
TOOLS=SDK/'build-tools/36.0.0';ANDROID=SDK/'platforms/android-37.0/android.jar'
OUT=ROOT/'build/comic-ad-fixture';OUT.mkdir(parents=True,exist_ok=True)
for sub in ['classes','dex','res/values']:(OUT/sub).mkdir(parents=True,exist_ok=True)
(OUT/'res/values/ids.xml').write_text('<resources/>',encoding='utf-8')
(OUT/'AndroidManifest.xml').write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.kongye.comicad.fixture" android:versionCode="1">
 <application android:debuggable="true" android:allowBackup="false" android:label="空叶广告漫画测试" android:theme="@android:style/Theme.Material.Light.NoActionBar">
  <activity android:name="com.kongye.fixture.AdActivity" android:exported="true">
   <intent-filter>
    <action android:name="android.intent.action.MAIN"/>
    <category android:name="android.intent.category.LAUNCHER"/>
   </intent-filter>
  </activity>
  <activity android:name="com.kongye.fixture.VideoActivity" android:exported="false"/>
  <activity android:name="com.kongye.fixture.ComicBrowserActivity" android:exported="true">
   <intent-filter>
    <action android:name="android.intent.action.VIEW"/>
    <category android:name="android.intent.category.DEFAULT"/>
    <category android:name="android.intent.category.BROWSABLE"/>
    <data android:scheme="https"/>
   </intent-filter>
  </activity>
 </application>
</manifest>""",encoding='utf-8')
def run(*args):subprocess.run([str(a) for a in args],check=True,stdout=subprocess.DEVNULL)
run(TOOLS/'aapt2.exe','compile','--dir',OUT/'res','-o',OUT/'resources.zip')
run(TOOLS/'aapt2.exe','link','-I',ANDROID,'--manifest',OUT/'AndroidManifest.xml','--min-sdk-version','26','--target-sdk-version','36','-o',OUT/'unsigned.apk',OUT/'resources.zip')
run(JDK/'bin/javac.exe','-encoding','UTF-8','-source','17','-target','17','-classpath',ANDROID,'-d',OUT/'classes',*sorted((ROOT/'tests/android-fixtures/comic-ad').glob('*.java')))
run(JDK/'bin/jar.exe','cf',OUT/'classes.jar','-C',OUT/'classes','.')
subprocess.run([str(TOOLS/'d8.bat'),'--lib',str(ANDROID),'--min-api','26','--output',str(OUT/'dex'),str(OUT/'classes.jar')],env=dict(os.environ,JAVA_HOME=str(JDK)),check=True,stdout=subprocess.DEVNULL)
with zipfile.ZipFile(OUT/'unsigned.apk','a',zipfile.ZIP_DEFLATED) as archive:
 archive.write(OUT/'dex/classes.dex','classes.dex')
 # AdActivity runs independently of the optional local comic samples.
 for name in ('en-fixture.jpg','ja-020.jpg'):
  sample=ROOT/'build/comic-feasibility'/name
  if sample.is_file():archive.write(sample,'assets/'+name)
keystore=Path.home()/'.android/debug.keystore'
if not keystore.exists():
 keystore=OUT/'fixture-debug.keystore'
 if not keystore.exists():
  run(JDK/'bin/keytool.exe','-genkeypair','-keystore',keystore,'-alias','androiddebugkey',
      '-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=Kongye Local Fixture',
      '-storepass','android','-keypass','android','-noprompt')
run(JDK/'bin/java.exe','--enable-native-access=ALL-UNNAMED','-jar',TOOLS/'lib/apksigner.jar','sign','--ks',keystore,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',OUT/'fixture.apk',OUT/'unsigned.apk')
print('Built',OUT/'fixture.apk')
