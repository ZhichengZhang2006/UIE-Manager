@echo off
cd /d "C:\Users\Zhingcheng Zhang\Desktop\软件体系结构-projects\UIE-Manager"
if not exist logs mkdir logs
"C:\Program Files\Java\jdk-17.0.5\bin\java.exe" -jar backend\target\uie-manager.jar > logs\app.log 2>&1
