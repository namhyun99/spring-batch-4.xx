package com.template.batch.job.trade.export;

import com.template.batch.entity.master.Trade;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TradeExportProcessorTest {

  private final TradeExportProcessor processor = new TradeExportProcessor();

  @Test
  void process_mapsFields() throws Exception {
    assertThat(processor.process(trade("P0000000000001", 99_999_999L)))
            .extracting("productCode", "tradeCode", "amount", "tradeNo")
            .containsExactly("P0000000000001", "01", 99_999_999L, "T0000000001");
  }

  @Test
  void process_negativeAmount_fails() {
    assertThatThrownBy(() -> processor.process(trade("P1", -1)))
            .isInstanceOf(TradeExportException.class)
            .hasMessage("거래 T0000000001: 거래금액 범위 초과(-1)");
  }

  @Test
  void process_productCodeTooLong_fails() {
    assertThatThrownBy(() -> processor.process(trade("P00000000000001", 1)))
            .isInstanceOf(TradeExportException.class)
            .hasMessage("거래 T0000000001: 상품코드 길이 초과");
  }

  @Test
  void process_nonAsciiProductCode_fails() {
    assertThatThrownBy(() -> processor.process(trade("상품1", 1)))
            .isInstanceOf(TradeExportException.class)
            .hasMessage("거래 T0000000001: 상품코드에 허용되지 않는 문자 포함");
  }

  private Trade trade(String productCode, long amount) {
    return Trade.builder()
            .tradeNo("T0000000001").tradeDate(LocalDate.of(2026, 12, 4))
            .productCode(productCode).tradeCode("01").amount(amount)
            .tradeDateTime(LocalDateTime.of(2026, 12, 4, 9, 0))
            .build();
  }
}
