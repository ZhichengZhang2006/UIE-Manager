@echo off
chcp 65001 >nul
title UIE 实验管理器
cd /d "%~dp0"

if not exist logs mkdir logs

set "JAVA_CMD=java"
if defined JAVA_HOME (
  if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
)

rem 优先使用已打包的 jar，没有就用 maven 跑
if exist "backend\target\uie-manager.jar" goto runjar
echo.
echo  未找到已构建的 jar，正在用 Maven 构建...
echo.
where mvn >nul 2>nul
if errorlevel 1 (
  echo  [错误] 未找到 Maven，也没有已构建的 jar。
  echo         请先安装 Maven，或在装有 JDK17 的环境里执行：mvn -f backend\pom.xml package
  pause
  exit /b 1
)
call mvn -f backend\pom.xml -DskipTests package
if errorlevel 1 (
  echo  [错误] 构建失败，请查看上面的输出。
  pause
  exit /b 1
)

:runjar
echo.
echo  UIE 实验管理器启动中...
echo  地址: http://127.0.0.1:4318
echo  关闭本窗口即停止服务
echo.
"%JAVA_CMD%" -jar backend\target\uie-manager.jar

if errorlevel 1 (
  echo.
  echo  服务异常退出。日志见 logs\ 目录，或上面的输出。
  pause
)
