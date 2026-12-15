import io
import logging

logger = logging.getLogger(__name__)

_ocr_instance = None
_ocr_failed = False


def ocr_available() -> bool:
    return _get_ocr() is not None


def _get_ocr():
    global _ocr_instance, _ocr_failed
    if _ocr_instance is not None:
        return _ocr_instance
    if _ocr_failed:
        return None
    try:
        from paddleocr import PaddleOCR

        _ocr_instance = PaddleOCR(use_angle_cls=True, lang="ch", show_log=False)
    except Exception as e:  # pragma: no cover - 依赖重型库，缺失时降级
        logger.warning("PaddleOCR 不可用，扫描件将使用占位文本: %s", e)
        _ocr_failed = True
        return None
    return _ocr_instance


def ocr_image(image_bytes: bytes) -> str:
    ocr = _get_ocr()
    if ocr is None:
        return ""
    try:
        from PIL import Image
        import numpy as np

        img = Image.open(io.BytesIO(image_bytes)).convert("RGB")
        arr = np.array(img)
        result = ocr.ocr(arr, cls=True)
        lines: list[str] = []
        for block in result or []:
            for item in block or []:
                if len(item) >= 2 and item[1]:
                    lines.append(str(item[1][0]))
        return "\n".join(lines)
    except Exception as e:  # pragma: no cover
        logger.warning("OCR 识别失败: %s", e)
        return ""


def ocr_pdf_page(page) -> str:
    pix = page.get_pixmap(dpi=150)
    return ocr_image(pix.tobytes("png"))
