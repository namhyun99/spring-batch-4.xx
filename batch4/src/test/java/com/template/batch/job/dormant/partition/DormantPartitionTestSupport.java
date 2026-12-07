package com.template.batch.job.dormant.partition;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 휴면 파티션 Job 테스트 공용: 회원 데이터, 실행·조회 도우미.
 */
public abstract class DormantPartitionTestSupport {

  /** 기준일 2027-01-01 → 2026-01-01 이전 로그인이 휴면 대상 (1단계 테스트와 같은 값) */
  protected static final String BASE_DATE = "2027-01-01";
  protected static final LocalDateTime OLD_LOGIN = LocalDateTime.of(2025, 6, 1, 0, 0);
  protected static final LocalDateTime RECENT_LOGIN = LocalDateTime.of(2026, 6, 1, 0, 0);
  protected static final LocalDateTime CREATED = LocalDateTime.of(2020, 1, 1, 0, 0);

  @Autowired
  protected JobLauncherTestUtils jobLauncherTestUtils;
  @Autowired
  protected BatchHistoryDao batchHistoryDao;
  @Autowired
  @Qualifier("masterDataSource")
  private DataSource masterDataSource;
  @Autowired
  @Qualifier("slaveDataSource")
  private DataSource slaveDataSource;

  protected JdbcTemplate master;
  protected JdbcTemplate slave;

  @BeforeEach
  void setUpDormantPartitionSupport() {
    master = new JdbcTemplate(masterDataSource);
    slave = new JdbcTemplate(slaveDataSource);
  }

  @AfterEach
  void clearDormantPartitionSupport() {
    clearTables();
  }

  protected void clearTables() {
    master.update("DELETE FROM USER_INFO");
    master.update("DELETE FROM BATCH_HISTORY");
    slave.update("DELETE FROM REST_USER_INFO");
  }

  protected void insertUser(String userId, String restFlag, LocalDateTime created, LocalDateTime lastLogin) {
    master.update("INSERT INTO USER_INFO(USER_ID, REST_FLAG, CREATE_DATE, LAST_LOGIN_DATE) VALUES (?, ?, ?, ?)",
            userId, restFlag, Timestamp.valueOf(created), lastLogin == null ? null : Timestamp.valueOf(lastLogin));
  }

  /** 휴면 대상 prefix001 ~ prefix{count} */
  protected void insertTargets(String prefix, int count) {
    for (int i = 1; i <= count; i++) {
      insertUser(String.format("%s%03d", prefix, i), "N", CREATED, OLD_LOGIN);
    }
  }

  /** gridSize 가 null 이면 넣지 않는다. Long·String 은 그대로 넣는다(명령줄 실행 흉내). */
  protected JobParameters params(long timestamp, Object gridSize) {
    JobParametersBuilder builder = new JobParametersBuilder()
            .addLong("timestamp", timestamp)
            .addString(BatchExecutionKey.JOB_TYPE, BatchJobType.DORMANT_PARTITION.getCode())
            .addString(DormantPartitionKeys.BASE_DATE, BASE_DATE);
    if (gridSize instanceof Long) {
      builder.addLong(DormantPartitionKeys.GRID_SIZE, (Long) gridSize);
    } else if (gridSize != null) {
      builder.addString(DormantPartitionKeys.GRID_SIZE, gridSize.toString());
    }
    return builder.toJobParameters();
  }

  protected JobExecution run(Job job, JobParameters params) throws Exception {
    return jobLauncherTestUtils.getJobLauncher().run(job, params);
  }

  protected BatchHistory history(JobExecution ex) {
    return batchHistoryDao.findOne(ex.getExecutionContext().getString(BatchExecutionKey.JOB_ID));
  }

  protected String restFlagOf(String userId) {
    return master.queryForObject("SELECT REST_FLAG FROM USER_INFO WHERE USER_ID = ?", String.class, userId);
  }

  /**
   * 이번 실행에서 실제로 실행된 워커 StepExecution (이름: {workerStepName}:partition{i}), 이름순.
   * 재시작 때 Spring Batch 는 이미 완료된 파티션의 StepExecution 도 메모리에만 만들어 두므로(id 없음, STARTING)
   * 저장된 것(id 있음)만 센다.
   */
  protected List<StepExecution> workers(JobExecution ex, String workerStepName) {
    return ex.getStepExecutions().stream()
            .filter(s -> s.getId() != null)
            .filter(s -> s.getStepName().startsWith(workerStepName + ":"))
            .sorted(Comparator.comparing(StepExecution::getStepName))
            .collect(Collectors.toList());
  }
}
