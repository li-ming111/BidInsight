"""生成演示用投标文件 PDF（含章节、业绩、投标函、授权书）。"""
from pathlib import Path

import fitz

OUT = Path(__file__).resolve().parent / "sample" / "标书样例.pdf"

PAGES = [
    "投标文件\n\n项目名称：演示项目\n招标人：演示招标人\n投标人：某某有限公司\n日期：2026年1月5日",
    "商务标\n\n投标函\n投标有效期为60天。\n投标人：某某有限公司\n日期：2026年1月5日",
    "技术标\n\n施工组织设计\n1. 编制依据\n2. 施工方案\n3. 质量保证措施",
    "业绩\n\n近三年类似项目业绩表\n项目一：某办公楼改造工程\n项目二：某学校扩建工程",
    "报价标\n\n投标报价一览表\n投标总价：人民币壹佰万元整",
    "法定代表人授权书\n\n本授权书声明：授权代表本公司参加本项目投标。\n法定代表人：张某\n日期：2026年1月5日",
]


def main() -> None:
    OUT.parent.mkdir(parents=True, exist_ok=True)
    doc = fitz.open()
    for text in PAGES:
        page = doc.new_page()
        page.insert_textbox(fitz.Rect(72, 72, 520, 760), text, fontname="china-s", fontsize=14)
    doc.save(OUT)
    doc.close()
    print(f"已生成 {OUT}")


if __name__ == "__main__":
    main()
