import subprocess, sys, json
out = subprocess.run(['netstat','-ano'], capture_output=True, text=True, errors='replace').stdout
pids = set()
for line in out.splitlines():
    if ':4318' in line and 'LISTENING' in line:
        pids.add(line.split()[-1])
print('pids', pids)
for p in pids:
    r = subprocess.run(['taskkill','/F','/PID',p], capture_output=True, text=True, errors='replace')
    print(p, r.returncode, (r.stdout or '').strip()[:120])
