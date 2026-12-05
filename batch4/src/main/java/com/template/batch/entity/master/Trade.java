package com.template.batch.entity.master;

import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 거래내역 (보내는 쪽 원천, master TRADE).
 */
@Getter
@Builder
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class Trade {
  private String tradeNo;               // 거래번호 (PK)
  private LocalDate tradeDate;          // 마감 기준 거래일자
  private String productCode;           // 상품코드
  private String tradeCode;             // 거래코드
  private long amount;                  // 거래금액
  private LocalDateTime tradeDateTime;  // 거래일시
}
