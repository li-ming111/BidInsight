package com.bidguard.review.dto;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

@Data
@ColumnWidth(20)
public class ReviewIssueExcel {
    @ExcelProperty("序号")
    @ColumnWidth(8)
    private Integer index;

    @ExcelProperty("规则编码")
    private String ruleCode;

    @ExcelProperty("严重程度")
    private String severity;

    @ExcelProperty("章节")
    private String chapter;

    @ExcelProperty("页码")
    @ColumnWidth(10)
    private Integer pageNo;

    @ExcelProperty("问题描述")
    @ColumnWidth(40)
    private String content;

    @ExcelProperty("修改建议")
    @ColumnWidth(40)
    private String suggestion;

    @ExcelProperty("法规依据")
    private String legalBasis;

    @ExcelProperty("复核状态")
    private String reviewStatus;
}
