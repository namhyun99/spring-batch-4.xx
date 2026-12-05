package com.template.batch.job.trade.load;

import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.trade.TradeTestSupport;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeTrailer;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

@SpringBootTest
class TradeLoadJobTest extends TradeTestSupport {

  private static final String TRADE_DATE = "2026-12-04";
  private static final LocalDate DATE = LocalDate.parse(TRADE_DATE);

  @Autowired
  @Qualifier(TradeLoadJobConfig.JOB_NAME)
  private Job job;

  @Test
  void load_3files_allLoaded() throws Exception {
    writeInboxFiles(DATE, 5000, 5000, 2345);

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(recvCount(DATE)).isEqualTo(12345);
    assertThat(recvCountByFile()).containsOnly(
            entry(TradeFileName.of(DATE, 1), 5000L),
            entry(TradeFileName.of(DATE, 2), 5000L),
            entry(TradeFileName.of(DATE, 3), 2345L));
    assertThat(slave.queryForObject("SELECT SUM(AMOUNT) FROM TRADE_RECV", Long.class)).isEqualTo(amountSum(12345));
    assertThat(fileNames(properties.getInboxDir())).isEmpty();
    assertThat(fileNames(workDir())).hasSize(3);

    BatchHistory h = history(ex);
    assertThat(h.getBatchStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(h.getJobType()).isEqualTo("TL");
    assertThat(h.getTotalCount()).isEqualTo(12345);
    assertThat(h.getProcessCount()).isEqualTo(12345);
    assertThat(h.getResultMessage()).isEqualTo("파일 3개 / 건수 12345 / 합계 " + amountSum(12345));
  }

  @Test
  void validate_trailerSumMismatch_rejected() throws Exception {
    List<Path> files = writeInboxFiles(DATE, 5000, 5000, 2345);
    long sumOfFile2 = amountSum(10000) - amountSum(5000);
    replaceLine(files.get(1), 5002, tradeFileCodec.formatTrailer(new TradeTrailer(5000, sumOfFile2 + 1)));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(recvCount(DATE)).isZero();
    assertThat(history(ex).getResultMessage()).startsWith("[tradeLoadValidateStep] TRADE_20261204_002.dat:5002 ");
  }

  @Test
  void validate_nonNumericAmount_rejected() throws Exception {
    List<Path> files = writeInboxFiles(DATE, 5000, 5000, 2345);
    String line = lines(files.get(0)).get(2);
    replaceLine(files.get(0), 3, line.substring(0, 17) + "0000A000" + line.substring(25));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).isEqualTo("[tradeLoadValidateStep] TRADE_20261204_001.dat:3 거래금액이 숫자가 아님");
  }

  @Test
  void validate_headerDateMismatch_rejected() throws Exception {
    List<Path> files = writeInboxFiles(DATE, 5000, 5000, 2345);
    replaceLine(files.get(0), 1, tradeFileCodec.formatHeader(
            new TradeHeader(DATE.minusDays(1), LocalDateTime.of(2026, 12, 5, 1, 0), 1, 3)));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).contains("TRADE_20261204_001.dat:1 ");
  }

  @Test
  void validate_missingSequence_rejected() throws Exception {
    List<Path> files = writeInboxFiles(DATE, 5000, 5000, 2345);
    Files.delete(files.get(1));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).contains("순번");
    assertThat(recvCount(DATE)).isZero();
  }

  @Test
  void validate_crlfLineEndings_accepted() throws Exception {
    for (Path file : writeInboxFiles(DATE, 5000, 5000, 2345)) {
      String crlf = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\n", "\r\n");
      Files.write(file, crlf.getBytes(StandardCharsets.UTF_8));
    }

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(recvCount(DATE)).isEqualTo(12345);
  }

  @Test
  void validate_trailingBlankLine_rejected() throws Exception {
    List<Path> files = writeInboxFiles(DATE, 5000, 5000, 2345);
    Files.write(files.get(2), "\n".getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.APPEND);

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).isEqualTo("[tradeLoadValidateStep] TRADE_20261204_003.dat:2348 F 뒤에 줄 있음");
  }

  @Test
  void prepare_noFiles_fails() throws Exception {
    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).isEqualTo("[tradeLoadPrepareStep] 파일 없음");
  }

  @Test
  void prepare_ignoresOtherDateAndTmp() throws Exception {
    Path inbox = properties.getInboxDir();
    Files.createDirectories(inbox);
    Files.write(inbox.resolve(TradeFileName.of(DATE.minusDays(1), 1)), "x".getBytes(StandardCharsets.UTF_8));
    Files.write(inbox.resolve(TradeFileName.tmpOf(DATE, 1)), "x".getBytes(StandardCharsets.UTF_8));

    JobExecution ex = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(ex).getResultMessage()).contains("파일 없음");
    assertThat(fileNames(inbox)).containsExactly("TRADE_20261203_001.dat", "TRADE_20261204_001.dat.tmp");
  }

  @Test
  void load_sameFilesTwice_noDuplicates() throws Exception {
    writeInboxFiles(DATE, 5000, 5000, 2345);
    run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));
    writeInboxFiles(DATE, 5000, 5000, 2345);

    JobExecution second = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(recvCount(DATE)).isEqualTo(12345);
    assertThat(fileNames(properties.getBackupDir())).hasSize(3);
  }

  @Test
  void load_correctedFiles_replacesDay() throws Exception {
    insertRecv("T9999999999", DATE.plusDays(1));
    writeInboxFiles(DATE, 5000, 5000, 2345);
    run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));
    writeInboxFiles(DATE, 5000, 5000, 2245);   // 마지막 100건을 뺀 정정본

    JobExecution second = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(recvCount(DATE)).isEqualTo(12245);
    assertThat(recvCount(DATE.plusDays(1))).isEqualTo(1);
  }

  @Test
  void load_invalidCorrection_keepsExisting() throws Exception {
    writeInboxFiles(DATE, 5000, 5000, 2345);
    run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));
    List<Path> corrected = writeInboxFiles(DATE, 5000, 5000, 2345);
    replaceLine(corrected.get(2), 2347, tradeFileCodec.formatTrailer(new TradeTrailer(2344, 0)));

    JobExecution second = run(job, params(TRADE_DATE, BatchJobType.TRADE_LOAD));

    assertThat(second.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(recvCount(DATE)).isEqualTo(12345);
  }

  private Path workDir() {
    return properties.getWorkDir().resolve("20261204");
  }

  private int recvCount(LocalDate date) {
    return slave.queryForObject("SELECT COUNT(*) FROM TRADE_RECV WHERE TRADE_DATE = ?", Integer.class, Date.valueOf(date));
  }

  private Map<String, Long> recvCountByFile() {
    return slave.queryForList("SELECT FILE_NAME, COUNT(*) AS CNT FROM TRADE_RECV GROUP BY FILE_NAME").stream()
            .collect(Collectors.toMap(r -> (String) r.get("FILE_NAME"), r -> ((Number) r.get("CNT")).longValue()));
  }

  private void insertRecv(String tradeNo, LocalDate date) {
    slave.update("INSERT INTO TRADE_RECV(TRADE_NO, TRADE_DATE, PRODUCT_CODE, TRADE_CODE, AMOUNT, TRADE_DATETIME, FILE_NAME, RECV_DATE) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            tradeNo, Date.valueOf(date), "P0000000000001", "01", 1, Timestamp.valueOf(date.atTime(9, 0)),
            TradeFileName.of(date, 1), Timestamp.valueOf(LocalDateTime.of(2026, 12, 6, 1, 0)));
  }
}
