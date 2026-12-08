@echo off
cd /d "E:\Work\MonitoringKlient"
if not exist Main.class (
    javac -encoding UTF-8 Main.java
)
start "" javaw -Dfile.encoding=UTF-8 -cp "E:\Work\MonitoringKlient" Main
