package com.template.batch.job.trade.file;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TradeFileLayoutTest {

  @Test
  void totalFiles_boundaries() {
    assertThat(TradeFileLayout.totalFiles(0)).isEqualTo(1);
    assertThat(TradeFileLayout.totalFiles(5000)).isEqualTo(1);
    assertThat(TradeFileLayout.totalFiles(5001)).isEqualTo(2);
    assertThat(TradeFileLayout.totalFiles(4_995_000)).isEqualTo(999);
    assertThatThrownBy(() -> TradeFileLayout.totalFiles(4_995_001)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void fileName_formatAndParse() {
    assertThat(TradeFileName.of(LocalDate.of(2026, 12, 4), 7)).isEqualTo("TRADE_20261204_007.dat");
    assertThat(TradeFileName.prefix(LocalDate.of(2026, 12, 4))).isEqualTo("TRADE_20261204_");
    assertThat(TradeFileName.seqOf("TRADE_20261204_007.dat")).isEqualTo(7);
    assertThatThrownBy(() -> TradeFileName.seqOf("TRADE_20261204_07.dat")).isInstanceOf(IllegalArgumentException.class);
  }
}
