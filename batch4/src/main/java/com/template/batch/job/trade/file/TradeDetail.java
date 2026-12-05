package com.template.batch.job.trade.file;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * D 레코드: 상품코드, 거래코드, 거래금액, 거래일시, 거래번호
 */
@Getter
@ToString
@NoArgsConstructor
public class TradeDetail implements TradeRecord {

  private String productCode;
  private String tradeCode;
  private long amount;
  private LocalDateTime tradeDateTime;
  private String tradeNo;
  @Setter
  private int lineNumber;

  public TradeDetail(String productCode, String tradeCode, long amount, LocalDateTime tradeDateTime, String tradeNo) {
    this.productCode = productCode;
    this.tradeCode = tradeCode;
    this.amount = amount;
    this.tradeDateTime = tradeDateTime;
    this.tradeNo = tradeNo;
  }
}
