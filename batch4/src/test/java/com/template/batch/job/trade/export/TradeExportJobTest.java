package com.template.batch.job.trade.export;

import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.trade.TradeTestSupport;
import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeRecord;
import com.template.batch.job.trade.file.TradeTrailer;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.item.file.LineMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.batch.core.JobParameters;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
class TradeExportJobTest extends TradeTestSupport {

  private static final String TRADE_DATE = "2026-12-04";
  private static final LocalDate DATE = LocalDate.parse(TRADE_DATE);

  @Autowired
  @Qualifier(TradeExportJobConfig.JOB_NAME)
  private Job job;
  @Autowired
  private TradeFileCodec codec;

  /** 기본은 실제 동작, 재시작 테스트에서만 N번째 처리에서 한 번 실패시킨다 (테스트마다 자동 reset) */
  @SpyBean
  private TradeExportProcessor processor;

  @Test
  void export_12345_splitsInto3Files() throws Exception {
    insertTrades(DATE, 12345);

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertExportFiles(DATE, 5000, 5000, 2345);

    long totalBytes = 0;
    for (String name : fileNames(properties.getExportDir())) {
      totalBytes += Files.size(properties.getExportDir().resolve(name));
    }
    BatchHistory h = history(ex);
    assertThat(h.getBatchStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(h.getJobType()).isEqualTo("TE");
    assertThat(h.getTotalCount()).isEqualTo(12345);
    assertThat(h.getProcessCount()).isEqualTo(12345);
    assertThat(h.getFileSize()).isEqualTo(totalBytes);
    assertThat(h.getResultMessage()).isEqualTo("파일 3개 / 건수 12345 / 합계 " + sourceSum(DATE));
  }

  @Test
  void export_exactly10000_noEmptyThirdFile() throws Exception {
    insertTrades(DATE, 10000);

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertExportFiles(DATE, 5000, 5000);
  }

  @Test
  void export_zeroTrades_writesHeaderAndTrailerOnly() throws Exception {
    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertExportFiles(DATE, 0);
    assertThat(lines(properties.getExportDir().resolve(TradeFileName.of(DATE, 1)))).hasSize(2);
    assertThat(history(ex).getResultMessage()).isEqualTo("파일 1개 / 건수 0 / 합계 0");
  }

  @Test
  void export_rerun_backsUpPreviousFiles() throws Exception {
    insertTrades(DATE, 12345);
    run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    JobExecution second = run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertExportFiles(DATE, 5000, 5000, 2345);
    List<String> backups = fileNames(properties.getBackupDir());
    assertThat(backups).hasSize(3).allMatch(n -> n.matches("TRADE_20261204_00[1-3]\\.dat\\.\\d{14}"));
  }

  @Test
  void export_amountOutOfRange_failsWithoutDatFiles() throws Exception {
    insertTrades(DATE, 10);
    master.update("UPDATE TRADE SET AMOUNT = 100000000 WHERE TRADE_NO = ?", tradeNo(5));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_EXPORT));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(fileNames(properties.getExportDir())).noneMatch(n -> n.endsWith(".dat"));
    assertThat(history(ex).getResultMessage()).startsWith("[tradeExportWriteStep] 거래 T0000000005");
  }

  @Test
  void restart_failureMidFile_resumesWithCorrectTrailers() throws Exception {
    assertRestartAfterFailureAt(2500);
  }

  /** 첫 파일의 마지막 chunk(4001~5000) 처리 중 실패: 첫 파일이 열린 채로 멈춘다 */
  @Test
  void restart_failureAtFileBoundary_lastChunkOfFile() throws Exception {
    assertRestartAfterFailureAt(4500);
  }

  /** 두 번째 파일의 첫 chunk(5001~6000) 처리 중 실패: 첫 파일은 닫혔고 두 번째 파일은 아직 없다 */
  @Test
  void restart_failureAtFileBoundary_firstChunkOfNextFile() throws Exception {
    assertRestartAfterFailureAt(5500);
  }

  private void assertRestartAfterFailureAt(int failAt) throws Exception {
    insertTrades(DATE, 12345);
    AtomicInteger calls = new AtomicInteger();
    doAnswer(inv -> {
      if (calls.incrementAndGet() == failAt) {
        throw new IllegalStateException("주입한 실패 " + failAt);
      }
      return inv.callRealMethod();
    }).when(processor).process(any());
    JobParameters params = params(TRADE_DATE, BatchJobType.TRADE_EXPORT);

    JobExecution failed = run(job, params);

    assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(fileNames(properties.getExportDir())).noneMatch(n -> n.endsWith(".dat"));

    JobExecution restarted = run(job, params);

    assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(restarted.getJobInstance().getInstanceId()).isEqualTo(failed.getJobInstance().getInstanceId());
    assertThat(stepNames(restarted)).doesNotContain(TradeExportJobConfig.PREPARE_STEP);
    assertExportFiles(DATE, 5000, 5000, 2345);
    assertThat(fileNames(properties.getBackupDir())).isEmpty();
    assertThat(history(restarted).getResultMessage()).isEqualTo("파일 3개 / 건수 12345 / 합계 " + sourceSum(DATE));
  }

  /**
   * export-dir 에 정식 파일만 순번대로 있고, 파일마다 H(순번/전체 수)·D·F(그 파일 건수·합계)가 맞으며
   * 전체 D 거래번호가 1번부터 빠짐없이 순서대로인지 확인한다.
   */
  void assertExportFiles(LocalDate date, int... detailCounts) throws Exception {
    Path dir = properties.getExportDir();
    List<String> expectedNames = new ArrayList<>();
    for (int seq = 1; seq <= detailCounts.length; seq++) {
      expectedNames.add(TradeFileName.of(date, seq));
    }
    assertThat(fileNames(dir)).containsExactlyElementsOf(expectedNames);

    LineMapper<TradeRecord> mapper = codec.lineMapper();
    int nextTradeNo = 1;
    for (int i = 0; i < detailCounts.length; i++) {
      List<String> lines = lines(dir.resolve(expectedNames.get(i)));
      assertThat(lines).as(expectedNames.get(i) + " 줄 수").hasSize(detailCounts[i] + 2);
      assertThat(lines).allMatch(l -> l.length() == 50);

      TradeHeader header = (TradeHeader) mapper.mapLine(lines.get(0), 1);
      assertThat(header.getTradeDate()).isEqualTo(date);
      assertThat(header.getFileSeq()).isEqualTo(i + 1);
      assertThat(header.getTotalFiles()).isEqualTo(detailCounts.length);

      long sum = 0;
      for (int n = 1; n <= detailCounts[i]; n++) {
        TradeDetail d = (TradeDetail) mapper.mapLine(lines.get(n), n + 1);
        assertThat(d.getTradeNo()).isEqualTo(tradeNo(nextTradeNo));
        assertThat(d.getAmount()).isEqualTo(amount(nextTradeNo));
        sum += d.getAmount();
        nextTradeNo++;
      }

      TradeTrailer trailer = (TradeTrailer) mapper.mapLine(lines.get(lines.size() - 1), lines.size());
      assertThat(trailer.getCount()).as(expectedNames.get(i) + " F 건수").isEqualTo(detailCounts[i]);
      assertThat(trailer.getAmountSum()).as(expectedNames.get(i) + " F 합계").isEqualTo(sum);
    }
  }
}
