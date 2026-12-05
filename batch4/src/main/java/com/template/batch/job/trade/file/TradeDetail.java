package com.template.batch.job.trade.file;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.springframework.batch.item.ResourceAware;
import org.springframework.core.io.Resource;

import java.time.LocalDateTime;

/**
 * D 레코드: 상품코드, 거래코드, 거래금액, 거래일시, 거래번호
 */
@Getter
@ToString
@NoArgsConstructor
public class TradeDetail implements TradeRecord, ResourceAware {

  private String productCode;
  private String tradeCode;
  private long amount;
  private LocalDateTime tradeDateTime;
  private String tradeNo;
  @Setter
  private int lineNumber;
  /** 읽은 파일명 (MultiResourceItemReader 가 채운다 — chunk 가 파일 경계에 걸쳐도 줄마다 정확하다) */
  private String fileName;

  public TradeDetail(String productCode, String tradeCode, long amount, LocalDateTime tradeDateTime, String tradeNo) {
    this.productCode = productCode;
    this.tradeCode = tradeCode;
    this.amount = amount;
    this.tradeDateTime = tradeDateTime;
    this.tradeNo = tradeNo;
  }

  @Override
  public void setResource(Resource resource) {
    this.fileName = resource.getFilename();
  }
}
