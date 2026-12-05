package com.template.batch.job.trade.load;

import com.template.batch.dao.slave.TradeRecvDao;
import com.template.batch.entity.slave.TradeRecv;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * TRADE_RECV upsert. write() 끝에서 flush 해 DB 오류가 커밋 시점이 아닌 재시도 범위 안에서 나게 한다.
 */
@Component
@RequiredArgsConstructor
public class TradeRecvWriter implements ItemWriter<TradeRecv> {

  private final TradeRecvDao tradeRecvDao;

  @Override
  public void write(List<? extends TradeRecv> items) {
    for (TradeRecv item : items) {
      tradeRecvDao.upsert(item);
    }
    tradeRecvDao.flush();
  }
}
