package com.template.batch.entity.master;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * 거래일자별 건수·금액 합계.
 */
@Getter
@Setter
@ToString
@NoArgsConstructor
public class TradeDaySummary {
  private long count;
  private long amountSum;
}
