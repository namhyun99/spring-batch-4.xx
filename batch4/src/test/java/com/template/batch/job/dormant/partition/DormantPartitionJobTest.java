package com.template.batch.job.dormant.partition;

import com.template.batch.BatchExecutionKey;
import com.template.batch.entity.master.BatchHistory;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.dormant.DormantUserJobConfig;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.JobParametersInvalidException;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.step.StepLocator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_WORKER_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_WORKER_STEP_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DormantPartitionJobTest extends DormantPartitionTestSupport {

  @Autowired
  @Qualifier(DormantPartitionKeys.JOB_NAME)
  private Job job;
  @Autowired
  @Qualifier(DormantUserJobConfig.JOB_NAME)
  private Job singleJob;

  @Test
  void normal_movesAndFlagsOnlyTargets() throws Exception {
    insertTargets("D", 20);
    insertNonTargets();

    JobExecution ex = run(job, params(System.nanoTime(), 4L));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<StepExecution> moves = workers(ex, MOVE_WORKER_STEP_NAME);
    assertThat(moves).extracting(StepExecution::getStepName).containsExactly(
            MOVE_WORKER_STEP_NAME + ":partition0", MOVE_WORKER_STEP_NAME + ":partition1",
            MOVE_WORKER_STEP_NAME + ":partition2", MOVE_WORKER_STEP_NAME + ":partition3");
    assertThat(moves).extracting(StepExecution::getReadCount).containsOnly(5);
    assertThat(workers(ex, FLAG_WORKER_STEP_NAME).stream().mapToInt(StepExecution::getWriteCount).sum()).isEqualTo(20);

    Long instanceId = ex.getJobInstance().getInstanceId();
    assertThat(slave.queryForObject(
            "SELECT COUNT(*) FROM REST_USER_INFO WHERE JOB_INSTANCE_ID = ? AND USER_ID LIKE 'D%'", Integer.class, instanceId))
            .isEqualTo(20);
    assertThat(master.queryForObject(
            "SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y' AND USER_ID LIKE 'D%'", Integer.class)).isEqualTo(20);
    assertNonTargetsUntouched();

    BatchHistory history = history(ex);
    assertThat(history.getBatchStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(history.getJobType()).isEqualTo(BatchJobType.DORMANT_PARTITION.getCode());
    assertThat(history.getTotalCount()).isEqualTo(20);
    assertThat(history.getProcessCount()).isEqualTo(20);
    assertThat(history.getUnprocessCount()).isZero();
    assertThat(history.getResultMessage()).isEqualTo("처리 20 / 성공 20 / skip 0 / 플래그 갱신 20");
  }

  @Test
  void normal_mixedLengthUserIds_coveredExactlyOnce() throws Exception {
    for (String id : new String[]{"A1", "A10", "A2", "A20", "A3", "B", "B1", "C"}) {
      insertUser(id, "N", CREATED, OLD_LOGIN);
    }

    JobExecution ex = run(job, params(System.nanoTime(), 3L));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(workers(ex, MOVE_WORKER_STEP_NAME).stream().mapToInt(StepExecution::getReadCount).sum()).isEqualTo(8);
    assertThat(slave.queryForObject("SELECT COUNT(*) FROM REST_USER_INFO", Integer.class)).isEqualTo(8);
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isEqualTo(8);
  }

  @Test
  void fewerTargetsThanGrid_emptyPartitionsComplete() throws Exception {
    insertTargets("D", 2);

    JobExecution ex = run(job, params(System.nanoTime(), 4L));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<StepExecution> moves = workers(ex, MOVE_WORKER_STEP_NAME);
    assertThat(moves).hasSize(4);
    assertThat(moves.stream().mapToInt(StepExecution::getReadCount).sum()).isEqualTo(2);
    assertThat(restFlagOf("D001")).isEqualTo("Y");
    assertThat(restFlagOf("D002")).isEqualTo("Y");
  }

  @Test
  void noTargets_completesWithZeroCounts() throws Exception {
    insertNonTargets();

    JobExecution ex = run(job, params(System.nanoTime(), null));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<StepExecution> moves = workers(ex, MOVE_WORKER_STEP_NAME);
    assertThat(moves).hasSize(4);
    assertThat(moves).extracting(StepExecution::getReadCount).containsOnly(0);
    assertThat(history(ex).getTotalCount()).isZero();
    assertNonTargetsUntouched();
  }

  @Test
  void skip_invalidUser_notMovedNorFlagged() throws Exception {
    insertTargets("D", 8);
    // 가입일보다 이전 로그인 → 데이터 이상으로 skip
    insertUser("X001", "N", LocalDateTime.of(2025, 6, 1, 0, 0), LocalDateTime.of(2025, 1, 1, 0, 0));

    JobExecution ex = run(job, params(System.nanoTime(), 4L));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(slave.queryForObject("SELECT COUNT(*) FROM REST_USER_INFO WHERE USER_ID = 'X001'", Integer.class)).isZero();
    assertThat(restFlagOf("X001")).isEqualTo("N");
    assertThat(history(ex).getUnprocessCount()).isEqualTo(1);
    assertThat(history(ex).getResultMessage()).contains("X001");
  }

  @Test
  void sameResultAsSingleJob() throws Exception {
    insertSameResultData();
    JobExecution single = run(singleJob, singleJobParams());
    assertThat(single.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<String> singleMoved = movedUserIds();
    List<Map<String, Object>> singleFlags = flags();

    clearTables();
    insertSameResultData();
    JobExecution partitioned = run(job, params(System.nanoTime(), 4L));
    assertThat(partitioned.getStatus()).isEqualTo(BatchStatus.COMPLETED);

    assertThat(movedUserIds()).isEqualTo(singleMoved);
    assertThat(flags()).isEqualTo(singleFlags);
  }

  @Test
  void normal_gridSizeMax_completes() throws Exception {
    insertTargets("D", 40);

    JobExecution ex = run(job, params(System.nanoTime(), 8L));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(workers(ex, MOVE_WORKER_STEP_NAME)).hasSize(8);
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isEqualTo(40);
  }

  @Test
  void gridSize_asString_accepted() throws Exception {
    insertTargets("D", 6);

    JobExecution ex = run(job, params(System.nanoTime(), "3"));

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(workers(ex, MOVE_WORKER_STEP_NAME)).hasSize(3);
  }

  @Test
  void stepNames_readableOutsideJobScope() throws Exception {
    // JobOperator.stop() 은 실행 중인 Job 밖(컨트롤러 스레드)에서 Step 이름을 조회한다
    StepLocator locator = (StepLocator) job;

    assertThat(locator.getStepNames()).contains(DormantPartitionKeys.MOVE_STEP_NAME, DormantPartitionKeys.FLAG_STEP_NAME);
    assertThat(locator.getStep(DormantPartitionKeys.MOVE_STEP_NAME).getName()).isEqualTo(DormantPartitionKeys.MOVE_STEP_NAME);
  }

  @Test
  void invalidGridSize_notStarted() {
    assertThatThrownBy(() -> run(job, params(System.nanoTime(), 0L)))
            .isInstanceOf(JobParametersInvalidException.class);
    assertThatThrownBy(() -> run(job, params(System.nanoTime(), 9L)))
            .isInstanceOf(JobParametersInvalidException.class);
  }

  /** 최근 로그인, 이미 휴면, 로그인 이력 없음 */
  private void insertNonTargets() {
    insertUser("R001", "N", CREATED, RECENT_LOGIN);
    insertUser("Y001", "Y", CREATED, OLD_LOGIN);
    insertUser("Z001", "N", CREATED, null);
  }

  private void assertNonTargetsUntouched() {
    assertThat(restFlagOf("R001")).isEqualTo("N");
    assertThat(restFlagOf("Y001")).isEqualTo("Y");
    assertThat(restFlagOf("Z001")).isEqualTo("N");
    assertThat(slave.queryForObject(
            "SELECT COUNT(*) FROM REST_USER_INFO WHERE USER_ID IN ('R001', 'Y001', 'Z001')", Integer.class)).isZero();
  }

  private void insertSameResultData() {
    insertTargets("D", 30);
    insertNonTargets();
    insertUser("X001", "N", LocalDateTime.of(2025, 6, 1, 0, 0), LocalDateTime.of(2025, 1, 1, 0, 0));
  }

  private JobParameters singleJobParams() {
    return new JobParametersBuilder()
            .addLong("timestamp", System.nanoTime())
            .addString(BatchExecutionKey.JOB_TYPE, BatchJobType.DORMANT.getCode())
            .addString("baseDate", BASE_DATE)
            .toJobParameters();
  }

  private List<String> movedUserIds() {
    return slave.queryForList("SELECT USER_ID FROM REST_USER_INFO ORDER BY USER_ID", String.class);
  }

  private List<Map<String, Object>> flags() {
    return master.queryForList("SELECT USER_ID, REST_FLAG FROM USER_INFO ORDER BY USER_ID");
  }
}
