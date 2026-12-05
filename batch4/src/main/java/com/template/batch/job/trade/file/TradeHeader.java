package com.template.batch.job.trade.file;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * H 레코드: 거래일자, 파일생성일시, 파일순번, 전체파일수
 */
@Getter
@ToString
@NoArgsConstructor
public class TradeHeader implements TradeRecord {

  private LocalDate tradeDate;
  private LocalDateTime createdAt;
  private int fileSeq;
  private int totalFiles;
  @Setter
  private int lineNumber;

  public TradeHeader(LocalDate tradeDate, LocalDateTime createdAt, int fileSeq, int totalFiles) {
    this.tradeDate = tradeDate;
    this.createdAt = createdAt;
    this.fileSeq = fileSeq;
    this.totalFiles = totalFiles;
  }
}
