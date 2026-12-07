"""Developer tool: the notebook's setup without the app, for headless tests in a Colab cell.
exec(open('/content/keep_one_person/tools/lab_setup.py').read())
Then e.g.:  !cd /content/keep_one_person && KOP_SAGE=1 python tools/film_bench.py v.mp4 0 20 0 better"""
import json
import os
import subprocess
import urllib.request

_BR = os.environ.get("KOP_BRANCH", "keep-one-person-next")
_URL = f"https://raw.githubusercontent.com/grok69420/minimal-launcher/{_BR}/Keep_One_Person.ipynb"
_nb = json.loads(urllib.request.urlopen(_URL).read())
_code = "".join(_nb["cells"][1]["source"])
_code = _code.split("# 3) Google Drive")[0]  # downloads + installs only (no Drive, no app)
_code = _code.replace('BRANCH = "keep-one-person"', f'BRANCH = "{_BR}"').replace(
    'BRANCH = "keep-one-person-next"', f'BRANCH = "{_BR}"')
exec(compile(_code, "notebook-setup", "exec"), globals())
wait_all()  # noqa: F821 (defined by the notebook code)
os.makedirs(R + "/sam2/checkpoints", exist_ok=True)  # noqa: F821
for _f in os.listdir(R + "/sam2_ckpt"):  # noqa: F821
    if not os.path.exists(f"{R}/sam2/checkpoints/{_f}"):  # noqa: F821
        os.replace(f"{R}/sam2_ckpt/{_f}", f"{R}/sam2/checkpoints/{_f}")  # noqa: F821
if os.environ.get("KOP_LAB_SVOR", "1") == "1":
    print("… film painter (SVOR) setup", flush=True)
    subprocess.run(f"bash {CODE}/tools/setup_svor.sh > /content/svor_setup.log 2>&1 && "  # noqa: F821
                   f"touch {R}/.svor_ready", shell=True, check=True)  # noqa: F821
print(f"✅ lab ready after {time.time() - T0:.0f} s", flush=True)  # noqa: F821
