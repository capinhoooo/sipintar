import io
import logging
import re

from fastapi import HTTPException, UploadFile, status
from pypdf import PasswordType, PdfReader

log = logging.getLogger("sipintar.uploads")

MB = 1024 * 1024
# Multipart framing and form fields on top of the file itself.
FORM_OVERHEAD = 64 * 1024
IMAGE_MAX = 4 * MB
PDF_MAX = 10 * MB
AUDIO_MAX = 25 * MB
PDF_MAX_PAGES = 60
PAGE_TEXT_MAX = 20_000
# pypdf parses whole content streams in memory; refuse pathological pages before extracting.
PAGE_CONTENT_MAX = 8 * MB


class PdfRejected(Exception):
    def __init__(self, message: str):
        super().__init__(message)
        self.message = message


def read_upload(file: UploadFile, max_bytes: int, too_large: str) -> bytes:
    """Reads at most max_bytes + 1 so an oversized part is rejected without buffering it twice."""
    data = file.file.read(max_bytes + 1)
    if len(data) > max_bytes:
        raise HTTPException(status.HTTP_413_CONTENT_TOO_LARGE, too_large)
    if not data:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "File yang dikirim kosong.")
    return data


def image_mime(data: bytes) -> str | None:
    """MIME type from magic bytes; the client-declared content type is not trusted."""
    if data.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp"
    return None


def is_pdf(data: bytes) -> bool:
    # The spec allows junk before the header; real PDFs from phones and laptops start with it.
    return b"%PDF-" in data[:1024]


def is_mp4_audio(data: bytes) -> bool:
    # ISO base media (m4a/mp4): box size, then the 'ftyp' box type.
    return len(data) >= 12 and data[4:8] == b"ftyp"


def _clean_page(text: str) -> str:
    lines = (" ".join(line.split()) for line in text.splitlines())
    return re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip()[:PAGE_TEXT_MAX]


def pdf_pages(data: bytes) -> list[str]:
    """Extracted text per page. Raises PdfRejected with a user-facing message."""
    try:
        reader = PdfReader(io.BytesIO(data))
        if reader.is_encrypted and reader.decrypt("") == PasswordType.NOT_DECRYPTED:
            raise PdfRejected("PDF ini dikunci kata sandi. Buka kuncinya dulu lalu unggah ulang.")
        count = len(reader.pages)
        if count > PDF_MAX_PAGES:
            raise PdfRejected(f"PDF maksimal {PDF_MAX_PAGES} halaman. File ini {count} halaman.")
        pages = []
        for page in reader.pages:
            contents = page.get_contents()
            if contents is not None and len(contents.get_data()) > PAGE_CONTENT_MAX:
                raise PdfRejected("Ada halaman PDF yang terlalu berat untuk dibaca.")
            pages.append(_clean_page(page.extract_text() or ""))
    except PdfRejected:
        raise
    except Exception as e:
        # pypdf raises many exception types on malformed input; none of them reach the client.
        log.warning("pdf parse failed", extra={"error_type": type(e).__name__})
        raise PdfRejected("File PDF rusak atau tidak bisa dibaca.") from e
    if count == 0:
        raise PdfRejected("PDF ini tidak punya halaman.")
    return pages
