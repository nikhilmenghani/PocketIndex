"""Synthetic Windows to Android format checks. No personal inputs required."""
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from urllib.error import HTTPError
from subprocess import run
import os
from transfer import pack, serve

here = Path(__file__).resolve().parent
work = here.parents[2] / "ai" / "PocketIndex"
work.mkdir(exist_ok=True, parents=True)
bin_dir = Path(os.environ["JAVA_HOME"]) / "bin" if "JAVA_HOME" in os.environ else Path(".")
with TemporaryDirectory(dir=work) as tmp:
    root = Path(tmp)
    pdf = root / "Demo.pdf"
    pdf.write_bytes(b"%PDF-synthetic test content")
    data = pack([pdf, pdf], "sampletemporary123", "Travel", "DEMO4312")
    assert b"DEMO4312" not in data and b"Demo.pdf" not in data
    server, url = serve(data, "127.0.0.1")
    try:
        try:
            urlopen(url + "bad", timeout=5)
            raise AssertionError("Unexpected route accepted")
        except HTTPError as e:
            assert e.code == 404
        with urlopen(url, timeout=5) as response:
            assert response.read() == data
    finally:
        server.done = True
    (root / "Demo.pidx").write_bytes(data)
    run([str(bin_dir / "javac"), "-d", tmp, here.parent / "app/src/main/java/dev/pocketindex/Crypto.java",
         here / "TransferCheck.java"], check=True)
    run([str(bin_dir / "java"), "dev.pocketindex.TransferCheck"], cwd=tmp, check=True)
