package com.template.batch.job.trade;

import com.template.batch.dao.master.TradeDao;
import com.template.batch.dao.slave.TradeRecvDao;
import com.template.batch.entity.master.Trade;
import com.template.batch.entity.slave.TradeRecv;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.trade.export.TradeExportJobConfig;
import com.template.batch.job.trade.load.TradeLoadJobConfig;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 보내는 쪽이 만든 파일을 받는 쪽이 그대로 적재하면 원천과 같아야 한다.
 */
@SpringBootTest
class TradeRoundTripTest extends TradeTestSupport {

  private static final String TRADE_DATE = "2026-12-04";
  private static final LocalDate DATE = LocalDate.parse(TRADE_DATE);

  @Autowired
  @Qualifier(TradeExportJobConfig.JOB_NAME)
  private Job exportJob;
  @Autowired
  @Qualifier(TradeLoadJobConfig.JOB_NAME)
  private Job loadJob;
  @Autowired
  private TradeDao tradeDao;
  @Autowired
  private TradeRecvDao tradeRecvDao;

  @Test
  void exportThenLoad_recvEqualsSource() throws Exception {
    insertTrades(DATE, 12345);

    JobExecution exported = run(exportJob, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));
    assertThat(exported.getStatus()).isEqualTo(BatchStatus.COMPLETED);

    Files.createDirectories(properties.getInboxDir());
    for (String name : fileNames(properties.getExportDir())) {
      Files.copy(properties.getExportDir().resolve(name), properties.getInboxDir().resolve(name));
    }
    JobExecution loaded = run(loadJob, params(TRADE_DATE, BatchJobType.TRADE_LOAD));
    assertThat(loaded.getStatus()).isEqualTo(BatchStatus.COMPLETED);

    List<String> source = tradeDao.findByTradeDate(DATE).stream().map(this::key).collect(Collectors.toList());
    List<String> received = tradeRecvDao.findByTradeDate(DATE).stream().map(this::key).collect(Collectors.toList());
    assertThat(received).hasSize(12345).containsExactlyElementsOf(source);
  }

  private String key(Trade t) {
    return String.join("|", t.getTradeNo(), t.getProductCode(), t.getTradeCode(),
            String.valueOf(t.getAmount()), t.getTradeDateTime().toString());
  }

  private String key(TradeRecv r) {
    return String.join("|", r.getTradeNo(), r.getProductCode(), r.getTradeCode(),
            String.valueOf(r.getAmount()), r.getTradeDateTime().toString());
  }
}
