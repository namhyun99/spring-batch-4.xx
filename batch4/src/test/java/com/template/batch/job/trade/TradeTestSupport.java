package com.template.batch.job.trade;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeFileName;
import com.template.batch.job.trade.file.TradeHeader;
import com.template.batch.job.trade.file.TradeTrailer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 거래내역 Job 테스트 공용: 임시 폴더, 거래 데이터, 실행·조회 도우미.
 */
public abstract class TradeTestSupport {

  @Autowired
  protected JobLauncherTestUtils jobLauncherTestUtils;
  @Autowired
  protected TradeFileProperties properties;
  @Autowired
  protected BatchHistoryDao batchHistoryDao;
  @Autowired
  protected TradeFileCodec tradeFileCodec;
  @Autowired
  @Qualifier("masterDataSource")
  private DataSource masterDataSource;
  @Autowired
  @Qualifier("slaveDataSource")
  private DataSource slaveDataSource;

  @TempDir
  protected Path tempDir;

  protected JdbcTemplate master;
  protected JdbcTemplate slave;

  @BeforeEach
  void setUpTradeSupport() {
    master = new JdbcTemplate(masterDataSource);
    slave = new JdbcTemplate(slaveDataSource);
    properties.setExportDir(tempDir.resolve("export"));
    properties.setBackupDir(tempDir.resolve("backup"));
    properties.setInboxDir(tempDir.resolve("inbox"));
    properties.setWorkDir(tempDir.resolve("work"));
  }

  @AfterEach
  void clearTradeSupport() {
    master.update("DELETE FROM TRADE");
    master.update("DELETE FROM BATCH_HISTORY");
    slave.update("DELETE FROM TRADE_RECV");
  }

  /** 거래번호 T0000000001 ~ n. 금액·상품코드는 번호로 정해진다 */
  protected void insertTrades(LocalDate date, int n) {
    List<Object[]> rows = new ArrayList<>();
    for (int i = 1; i <= n; i++) {
      rows.add(new Object[]{tradeNo(i), Date.valueOf(date), productCode(i), "01", amount(i),
              Timestamp.valueOf(date.atTime(9, 0).plusSeconds(i))});
    }
    master.batchUpdate("INSERT INTO TRADE(TRADE_NO, TRADE_DATE, PRODUCT_CODE, TRADE_CODE, AMOUNT, TRADE_DATETIME) VALUES (?, ?, ?, ?, ?, ?)", rows);
  }

  /**
   * inbox-dir 에 받는 쪽 입력 파일을 만든다. 내용 규칙은 insertTrades 와 같다(거래번호 1번부터 이어서).
   * 모든 줄은 LF 로 끝난다.
   */
  protected List<Path> writeInboxFiles(LocalDate date, int... detailCounts) throws IOException {
    Path inbox = properties.getInboxDir();
    Files.createDirectories(inbox);
    List<Path> files = new ArrayList<>();
    int next = 1;
    for (int seq = 1; seq <= detailCounts.length; seq++) {
      StringBuilder sb = new StringBuilder();
      sb.append(tradeFileCodec.formatHeader(new TradeHeader(date, LocalDateTime.of(2026, 12, 5, 1, 0), seq, detailCounts.length))).append('\n');
      long sum = 0;
      for (int n = 0; n < detailCounts[seq - 1]; n++, next++) {
        TradeDetail d = new TradeDetail(productCode(next), "01", amount(next), date.atTime(9, 0).plusSeconds(next), tradeNo(next));
        sb.append(tradeFileCodec.detailAggregator().aggregate(d)).append('\n');
        sum += d.getAmount();
      }
      sb.append(tradeFileCodec.formatTrailer(new TradeTrailer(detailCounts[seq - 1], sum))).append('\n');
      Path file = inbox.resolve(TradeFileName.of(date, seq));
      Files.write(file, sb.toString().getBytes(StandardCharsets.UTF_8));
      files.add(file);
    }
    return files;
  }

  /** 1부터 n 번까지 거래 금액 합 */
  protected static long amountSum(int n) {
    long sum = 0;
    for (int i = 1; i <= n; i++) {
      sum += amount(i);
    }
    return sum;
  }

  /** 파일의 lineNumber(1부터) 번째 줄을 바꾼다. 줄 구분자는 LF 로 다시 쓴다 */
  protected static void replaceLine(Path file, int lineNumber, String newLine) throws IOException {
    List<String> lines = lines(file);
    lines.set(lineNumber - 1, newLine);
    Files.write(file, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
  }

  protected static String tradeNo(int i) {
    return String.format("T%010d", i);
  }

  protected static String productCode(int i) {
    return String.format("P%013d", i % 100);
  }

  protected static long amount(int i) {
    return (i % 1000) * 100L + 1;
  }

  protected long sourceSum(LocalDate date) {
    return master.queryForObject("SELECT COALESCE(SUM(AMOUNT), 0) FROM TRADE WHERE TRADE_DATE = ?", Long.class, Date.valueOf(date));
  }

  protected JobParameters params(String tradeDate, BatchJobType jobType) {
    return new JobParametersBuilder()
            .addLong("timestamp", System.nanoTime())
            .addString(BatchExecutionKey.JOB_TYPE, jobType.getCode())
            .addString("tradeDate", tradeDate)
            .toJobParameters();
  }

  protected JobExecution run(Job job, JobParameters params) throws Exception {
    return jobLauncherTestUtils.getJobLauncher().run(job, params);
  }

  protected BatchHistory history(JobExecution ex) {
    return batchHistoryDao.findOne(ex.getExecutionContext().getString(BatchExecutionKey.JOB_ID));
  }

  protected static List<String> lines(Path file) throws IOException {
    return Files.readAllLines(file, StandardCharsets.UTF_8);
  }

  /** 폴더 안 파일 이름 (이름 순). 폴더가 없으면 빈 목록 */
  protected static List<String> fileNames(Path dir) throws IOException {
    if (!Files.isDirectory(dir)) {
      return new ArrayList<>();
    }
    try (Stream<Path> s = Files.list(dir)) {
      return s.map(p -> p.getFileName().toString()).sorted().collect(Collectors.toList());
    }
  }

  protected static List<String> stepNames(JobExecution ex) {
    return ex.getStepExecutions().stream().map(s -> s.getStepName()).collect(Collectors.toList());
  }
}
