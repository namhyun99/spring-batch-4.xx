package com.template.batch.job.trade.export;

import com.template.batch.entity.master.Trade;
import com.template.batch.job.trade.file.TradeDetail;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.stereotype.Component;

import static com.template.batch.job.trade.file.TradeFileLayout.*;

/**
 * 거래 → D 레코드. 파일 형식에 담을 수 없는 거래는 건너뛰지 않고 Job 을 실패시킨다(일마감 파일은 전체가 맞아야 한다).
 */
@Component
public class TradeExportProcessor implements ItemProcessor<Trade, TradeDetail> {

  @Override
  public TradeDetail process(Trade trade) {
    if (trade.getAmount() < 0 || trade.getAmount() > MAX_AMOUNT) {
      throw fail(trade, "거래금액 범위 초과(" + trade.getAmount() + ")");
    }
    checkText(trade, trade.getProductCode(), PRODUCT_CODE_LENGTH, "상품코드");
    checkText(trade, trade.getTradeCode(), TRADE_CODE_LENGTH, "거래코드");
    checkText(trade, trade.getTradeNo(), TRADE_NO_LENGTH, "거래번호");

    return new TradeDetail(trade.getProductCode(), trade.getTradeCode(), trade.getAmount(),
            trade.getTradeDateTime(), trade.getTradeNo());
  }

  /** 출력 가능한 ASCII 만, 필드 길이 이내 (한 글자 = 1바이트여야 50바이트 고정 길이가 지켜진다) */
  private void checkText(Trade trade, String value, int maxLength, String name) {
    if (value == null) {
      throw fail(trade, name + " 없음");
    }
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (c < 0x20 || c > 0x7E) {
        throw fail(trade, name + "에 허용되지 않는 문자 포함");
      }
    }
    if (value.length() > maxLength) {
      throw fail(trade, name + " 길이 초과");
    }
  }

  private TradeExportException fail(Trade trade, String reason) {
    return new TradeExportException("거래 " + trade.getTradeNo() + ": " + reason);
  }
}
