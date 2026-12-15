"""离线哈希向量：字符/词 n-gram 哈希到固定维度，无模型依赖也可检索。

生产可替换为 bge-m3（OpenAI 兼容 /embeddings 接口），保持 embed_texts 签名不变。
"""
import hashlib
import math
import re

DIM = 256
_WORD = re.compile(r"[a-zA-Z0-9]+")
_CJK = re.compile(r"[\u4e00-\u9fff]")


def tokenize(text: str) -> list[str]:
    words = [w.lower() for w in _WORD.findall(text)]
    cjk = _CJK.findall(text)
    bigrams = ["".join(pair) for pair in zip(cjk, cjk[1:])]
    return words + cjk + bigrams


def embed_text(text: str) -> list[float]:
    vec = [0.0] * DIM
    for token in tokenize(text):
        digest = hashlib.md5(token.encode("utf-8")).digest()
        index = int.from_bytes(digest[:4], "little") % DIM
        vec[index] += 1.0 if digest[4] & 1 else -1.0
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


def embed_texts(texts: list[str]) -> list[list[float]]:
    return [embed_text(t) for t in texts]
