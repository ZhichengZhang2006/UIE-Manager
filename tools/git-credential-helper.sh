#!/bin/sh
# Git credential helper：从 GitHub Desktop 的凭据管理器取 token。
# 不把 token 写进任何配置文件或命令行，避免泄露到进程列表与 git config。
GCM="/c/Users/Zhingcheng Zhang/AppData/Local/GitHubDesktop/app-3.5.5/resources/app/git/mingw64/bin/git-credential-manager.exe"
exec "$GCM" "$@"
