package com.template.batch.job.trade.load;

import com.template.batch.entity.slave.TradeRecv;
import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeRecord;
import org.springframework.batch.item.ItemProcessor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * H/F 는 거르고(null), D → TradeRecv(거래일자, 읽은 파일명, 적재 시각).
 */
public class TradeLoadProcessor implements ItemProcessor<TradeRecord, TradeRecv> {

  private final LocalDate tradeDate;
  /** 한 Step 실행 동안 같은 적재 시각 */
  private final LocalDateTime recvDate = LocalDateTime.now();

  public TradeLoadProcessor(LocalDate tradeDate) {
    this.tradeDate = tradeDate;
  }

  @Override
  public TradeRecv process(TradeRecord record) {
    if (!(record instanceof TradeDetail)) {
      return null;
    }
    TradeDetail d = (TradeDetail) record;
    return TradeRecv.builder()
            .tradeNo(d.getTradeNo())
            .tradeDate(tradeDate)
            .productCode(d.getProductCode())
            .tradeCode(d.getTradeCode())
            .amount(d.getAmount())
            .tradeDateTime(d.getTradeDateTime())
            .fileName(d.getFileName())
            .recvDate(recvDate)
            .build();
  }
}
