package com.template.batch.job.trade.file;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * F 레코드: 이 파일의 D 건수, D 금액 합계
 */
@Getter
@ToString
@NoArgsConstructor
public class TradeTrailer implements TradeRecord {

  private long count;
  private long amountSum;
  @Setter
  private int lineNumber;

  public TradeTrailer(long count, long amountSum) {
    this.count = count;
    this.amountSum = amountSum;
  }
}
