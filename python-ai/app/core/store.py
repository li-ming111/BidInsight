from collections import OrderedDict

from app.schemas import ParseResult

MAX_DOCS = 20
_docs: "OrderedDict[int, ParseResult]" = OrderedDict()


def put_doc(document_id: int, result: ParseResult) -> None:
    _docs[document_id] = result
    _docs.move_to_end(document_id)
    while len(_docs) > MAX_DOCS:
        _docs.popitem(last=False)


def get_doc(document_id: int) -> ParseResult | None:
    result = _docs.get(document_id)
    if result is not None:
        _docs.move_to_end(document_id)
    return result


def clear_docs() -> None:
    _docs.clear()
