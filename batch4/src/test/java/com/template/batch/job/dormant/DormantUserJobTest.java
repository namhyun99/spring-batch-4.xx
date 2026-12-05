package com.template.batch.job.dormant;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.dao.slave.DormantRestUserDao;
import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.slave.RestUserInfo;
import com.template.batch.entity.type.BatchJobType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DormantUserJobTest {

  /** 기준일 2027-01-01 → 2026-01-01 이전 로그인이 휴면 대상 */
  private static final String BASE_DATE = "2027-01-01";
  private static final LocalDateTime OLD_LOGIN = LocalDateTime.of(2025, 6, 1, 0, 0);
  private static final LocalDateTime RECENT_LOGIN = LocalDateTime.of(2026, 6, 1, 0, 0);
  private static final LocalDateTime CREATED = LocalDateTime.of(2020, 1, 1, 0, 0);

  @Autowired
  private JobLauncherTestUtils jobLauncherTestUtils;
  @Autowired
  @Qualifier(DormantUserJobConfig.JOB_NAME)
  private Job job;
  @Autowired
  private DormantRestUserDao dormantRestUserDao;
  @Autowired
  private BatchHistoryDao batchHistoryDao;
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
    master.update("DELETE FROM USER_INFO");
    master.update("DELETE FROM BATCH_HISTORY");
    slave.update("DELETE FROM REST_USER_INFO");
  }

  @Test
  void normal_movesAndFlagsOnlyTargets() throws Exception {
    insertUser("D001", "N", CREATED, OLD_LOGIN);
    insertUser("D002", "N", CREATED, OLD_LOGIN);
    insertUser("R001", "N", CREATED, RECENT_LOGIN);
    insertUser("Y001", "Y", CREATED, OLD_LOGIN);
    insertUser("Z001", "N", CREATED, null);

    JobExecution ex = run(params());

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(dormantRestUserDao.findByJobInstanceId(ex.getJobInstance().getInstanceId()))
            .extracting(RestUserInfo::getUserId).containsExactly("D001", "D002");
    assertThat(restFlagOf("D001")).isEqualTo("Y");
    assertThat(restFlagOf("D002")).isEqualTo("Y");
    assertThat(restFlagOf("R001")).isEqualTo("N");
    assertThat(restFlagOf("Z001")).isEqualTo("N");

    BatchHistory h = history(ex);
    assertThat(h.getBatchStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(h.getResultCode()).isEqualTo("COMPLETED");
    assertThat(h.getJobType()).isEqualTo("DM");
    assertThat(h.getName()).isEqualTo("dormantUserJob");
    assertThat(h.getTotalCount()).isEqualTo(2);
    assertThat(h.getProcessCount()).isEqualTo(2);
    assertThat(h.getUnprocessCount()).isZero();
    assertThat(h.getStartDate()).isNotNull();
    assertThat(h.getEndDate()).isNotNull();
    assertThat(h.getResultMessage()).isEqualTo("처리 2 / 성공 2 / skip 0 / 플래그 갱신 2");
  }

  @Test
  void skip_invalidUser_notMovedNorFlagged() throws Exception {
    insertUser("D001", "N", CREATED, OLD_LOGIN);
    // 가입(2025-06-01) 전에 로그인(2025-01-01)한 이상 데이터
    insertUser("X001", "N", LocalDateTime.of(2025, 6, 1, 0, 0), LocalDateTime.of(2025, 1, 1, 0, 0));

    JobExecution ex = run(params());

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(dormantRestUserDao.findOne("X001")).isNull();
    assertThat(restFlagOf("X001")).isEqualTo("N");
    assertThat(restFlagOf("D001")).isEqualTo("Y");

    BatchHistory h = history(ex);
    assertThat(h.getUnprocessCount()).isEqualTo(1);
    assertThat(h.getResultMessage()).contains("skip: X001(");
  }

  @Test
  void noTargets_completesWithZeroCounts() throws Exception {
    insertUser("R001", "N", CREATED, RECENT_LOGIN);

    JobExecution ex = run(params());

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(history(ex).getResultMessage()).isEqualTo("처리 0 / 성공 0 / skip 0 / 플래그 갱신 0");
  }

  // ---- helpers ----

  private JobParameters params() {
    return params(System.nanoTime());
  }

  private JobParameters params(long timestamp) {
    return new JobParametersBuilder()
            .addLong("timestamp", timestamp)
            .addString(BatchExecutionKey.JOB_TYPE, BatchJobType.DORMANT.getCode())
            .addString("baseDate", BASE_DATE)
            .toJobParameters();
  }

  private JobExecution run(JobParameters params) throws Exception {
    return jobLauncherTestUtils.getJobLauncher().run(job, params);
  }

  private BatchHistory history(JobExecution ex) {
    return batchHistoryDao.findOne(ex.getExecutionContext().getString(BatchExecutionKey.JOB_ID));
  }

  private String restFlagOf(String userId) {
    return master.queryForObject("SELECT REST_FLAG FROM USER_INFO WHERE USER_ID = ?", String.class, userId);
  }

  private void insertUser(String userId, String restFlag, LocalDateTime createDate, LocalDateTime lastLoginDate) {
    master.update("INSERT INTO USER_INFO(USER_ID, REST_FLAG, CREATE_DATE, LAST_LOGIN_DATE) VALUES (?, ?, ?, ?)",
            userId, restFlag, Timestamp.valueOf(createDate),
            lastLoginDate == null ? null : Timestamp.valueOf(lastLoginDate));
  }
}
