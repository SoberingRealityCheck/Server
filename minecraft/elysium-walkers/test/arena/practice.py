# Starts the mech practice ground on Clay's Mac. usage: practice.py [check]   check: only says what it would do, opens nothing.
# The first start makes the world "mechs" (mech_arena.jar does it); later starts open it again. Delete saves/mechs for a fresh one.
# It borrows the launch tools, game files and natives of ~/chunks3-mac-test, as the robot practice ground does.
import json, pathlib, shutil, subprocess, sys
T=pathlib.Path.home()/"chunks3-mac-test"; G=T/"mech-practice"; check="check" in sys.argv
sh=lambda c: subprocess.run(c,shell=True,capture_output=True,text=True).stdout.strip()
if not check and sh("pgrep -x java"): sys.exit("A Java game is already open. Close it first, then double-click this again.")
if shutil.disk_usage("/").free<3.1*2**30: sys.exit("Less than 3 GB free on this Mac, so I didn't start it.")
made=(G/"saves/mechs/level.dat").exists()
M=pathlib.Path.home()/"Library/Application Support/ModrinthApp/meta"; V="26.2-0.20.1"; d=json.load(open(M/f"versions/{V}/{V}.json")); N=T/"natives"
cmd=["/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home/bin/java","-Xms1G","-Xmx4G","-XX:+UseZGC","-XX:+UseCompactObjectHeaders","-XstartOnFirstThread","--sun-misc-unsafe-memory-access=allow","--enable-native-access=ALL-UNNAMED",
 f"-Djna.tmpdir={N}",f"-Dorg.lwjgl.system.SharedLibraryExtractPath={N}",f"-Dio.netty.native.workdir={N}",*([] if made else ["-Darena.new=true"]),
 "-cp",sh(f"python3 {T}/tools/launch.py --cp"),d["mainClass"],"--username","Tester","--version",V,"--gameDir",str(G),"--assetsDir",str(M/"assets"),"--assetIndex",d["assetIndex"]["id"],
 "--uuid","00000000000000000000000000000001","--accessToken","0","--versionType","test","--width","1512","--height","945",*(["--quickPlaySingleplayer","mechs"] if made else [])]
if check: print("ready,","opens the world again" if made else "makes a new world"); sys.exit()
(G/"logs").mkdir(exist_ok=True)
subprocess.Popen(["caffeinate","-di",*cmd],cwd=G,stdout=open(G/"logs/out.txt","w"),stderr=subprocess.STDOUT,start_new_session=True)
print("Starting. The game window comes up in about half a minute. You can close this window.")
