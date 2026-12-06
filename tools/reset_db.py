"""重置演示数据库：停服 -> 删库 -> 重启后自动重新灌入示例数据。"""
import subprocess, sys, os, time, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PORT = "4318"

def kill_port():
    out = subprocess.run(["netstat", "-ano"], capture_output=True, text=True, errors="replace").stdout
    pids = {l.split()[-1] for l in out.splitlines() if ":" + PORT in l and "LISTENING" in l}
    for p in pids:
        subprocess.run(["taskkill", "/F", "/PID", p], capture_output=True)
        print("killed", p)
    return pids

if __name__ == "__main__":
    kill_port()
    time.sleep(2)
    db = os.path.join(ROOT, "data", "db")
    if os.path.isdir(db):
        shutil.rmtree(db, ignore_errors=True)
        print("removed", db)
    print("done")
