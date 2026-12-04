"""Private, single-flight DOCX -> static PDF conversion. Never published through nginx."""
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
import os
import signal
import subprocess
import tempfile

MAX_INPUT = 6 * 1024 * 1024
MAX_OUTPUT = 10 * 1024 * 1024


def convert(content: bytes) -> bytes:
    with tempfile.TemporaryDirectory(prefix="certificate-") as work:
        root = Path(work)
        source = root / "certificate.docx"
        source.write_bytes(content)
        profile = root / "profile"
        (profile / "user").mkdir(parents=True)
        # Disable all macros and automatic document-link updates, even in the sandbox.
        (profile / "user" / "registrymodifications.xcu").write_text(
            '<oor:items xmlns:oor="http://openoffice.org/2001/registry">'
            '<item oor:path="/org.openoffice.Office.Common/Security/Scripting">'
            '<prop oor:name="MacroSecurityLevel" oor:op="fuse"><value>3</value></prop></item>'
            '<item oor:path="/org.openoffice.Office.Writer/Content/Update">'
            '<prop oor:name="Link" oor:op="fuse"><value>2</value></prop></item></oor:items>',
            encoding="utf-8",
        )
        process = subprocess.Popen(
            ["libreoffice", f"-env:UserInstallation={profile.as_uri()}", "--headless",
             "--nologo", "--nodefault", "--norestore", "--convert-to", "pdf:writer_pdf_Export",
             "--outdir", str(root), str(source)],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
            start_new_session=True, env={**os.environ, "HOME": str(root)},
        )
        try:
            result = process.wait(timeout=30)
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGKILL)
            process.wait()
            raise ValueError("Conversion timed out") from None
        target = root / "certificate.pdf"
        if result != 0 or not target.is_file() or not 8 <= target.stat().st_size <= MAX_OUTPUT:
            raise ValueError("Invalid conversion output")
        return target.read_bytes()


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200 if self.path == "/health" else 404)
        self.end_headers()

    def do_POST(self):
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if self.path != "/convert" or not 20 <= size <= MAX_INPUT:
                self.send_error(400)
                return
            self.connection.settimeout(10)
            content = self.rfile.read(size)
            if len(content) != size or not content.startswith(b"PK"):
                raise ValueError("Invalid input")
            pdf = convert(content)
            self.send_response(200)
            self.send_header("Content-Type", "application/pdf")
            self.send_header("Content-Length", str(len(pdf)))
            self.end_headers()
            self.wfile.write(pdf)
        except (ValueError, OSError, TimeoutError):
            self.send_error(422, "Conversion unavailable")

    def log_message(self, *_):
        pass  # Do not log documents, request headers, filenames or personal data.


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", 8010), Handler).serve_forever()
