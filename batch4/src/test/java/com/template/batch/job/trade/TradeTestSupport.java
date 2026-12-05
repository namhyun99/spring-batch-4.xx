package com.template.batch.job.trade;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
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
