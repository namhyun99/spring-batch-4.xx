package com.template.batch.entity.slave;

import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 수신 거래내역 (받는 쪽, slave TRADE_RECV).
 */
@Getter
@Builder
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class TradeRecv {
  private String tradeNo;               // 거래번호 (PK)
  private LocalDate tradeDate;          // H 레코드의 거래일자
  private String productCode;
  private String tradeCode;
  private long amount;
  private LocalDateTime tradeDateTime;
  private String fileName;              // 적재한 파일명
  private LocalDateTime recvDate;       // 적재 시각
}
