package com.template.batch.job.trade;

import com.template.batch.dao.master.TradeDao;
import com.template.batch.dao.slave.TradeRecvDao;
import com.template.batch.entity.master.Trade;
import com.template.batch.entity.master.TradeDaySummary;
import com.template.batch.entity.slave.TradeRecv;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TradeDaoTest {

  private static final LocalDate D4 = LocalDate.of(2026, 12, 4);
  private static final LocalDate D5 = LocalDate.of(2026, 12, 5);

  @Autowired
  private TradeDao tradeDao;
  @Autowired
  private TradeRecvDao tradeRecvDao;
  @Autowired
  @Qualifier("masterDataSource")
  private DataSource masterDataSource;
  @Autowired
  @Qualifier("slaveDataSource")
  private DataSource slaveDataSource;

  private JdbcTemplate master;
  private JdbcTemplate slave;

  @BeforeEach
  void setUp() {
    master = new JdbcTemplate(masterDataSource);
    slave = new JdbcTemplate(slaveDataSource);
  }

  @AfterEach
  void clear() {
    master.update("DELETE FROM TRADE");
    slave.update("DELETE FROM TRADE_RECV");
  }

  @Test
  void summarize_and_find() {
    insertTrade("T0000000002", D4, 1500);
    insertTrade("T0000000001", D4, 2500);
    insertTrade("T0000000003", D5, 9999);

    TradeDaySummary summary = tradeDao.summarizeByTradeDate(D4);
    assertThat(summary.getCount()).isEqualTo(2);
    assertThat(summary.getAmountSum()).isEqualTo(4000);

    TradeDaySummary empty = tradeDao.summarizeByTradeDate(LocalDate.of(2026, 12, 6));
    assertThat(empty.getCount()).isZero();
    assertThat(empty.getAmountSum()).isZero();

    assertThat(tradeDao.findByTradeDate(D4)).extracting(Trade::getTradeNo)
            .containsExactly("T0000000001", "T0000000002");
  }

  @Test
  void recv_upsert_delete() {
    tradeRecvDao.upsert(recv("T0000000001", D4, 1000));
    tradeRecvDao.upsert(recv("T0000000001", D4, 2000));
    tradeRecvDao.upsert(recv("T0000000002", D5, 3000));

    assertThat(tradeRecvDao.findByTradeDate(D4)).extracting(TradeRecv::getAmount).containsExactly(2000L);

    // BATCH executor 라 반환값은 실제 건수가 아니다 — 결과 데이터로 확인한다
    tradeRecvDao.deleteByTradeDate(D4);
    assertThat(tradeRecvDao.findByTradeDate(D4)).isEmpty();
    assertThat(tradeRecvDao.findByTradeDate(D5)).extracting(TradeRecv::getTradeNo).containsExactly("T0000000002");
  }

  private void insertTrade(String tradeNo, LocalDate tradeDate, long amount) {
    master.update("INSERT INTO TRADE(TRADE_NO, TRADE_DATE, PRODUCT_CODE, TRADE_CODE, AMOUNT, TRADE_DATETIME) VALUES (?, ?, ?, ?, ?, ?)",
            tradeNo, Date.valueOf(tradeDate), "P0000000000001", "01", amount,
            Timestamp.valueOf(tradeDate.atTime(9, 0)));
  }

  private TradeRecv recv(String tradeNo, LocalDate tradeDate, long amount) {
    return TradeRecv.builder()
            .tradeNo(tradeNo).tradeDate(tradeDate).productCode("P0000000000001").tradeCode("01")
            .amount(amount).tradeDateTime(tradeDate.atTime(9, 0))
            .fileName("TRADE_20261204_001.dat").recvDate(LocalDateTime.of(2026, 12, 5, 1, 0))
            .build();
  }
}
