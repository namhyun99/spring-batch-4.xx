package com.template.batch.job.dormant.partition;

import com.template.batch.entity.slave.RestUserInfo;
import com.template.batch.job.dormant.DormantUserFlagWriter;
import com.template.batch.job.dormant.DormantUserMoveWriter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.item.ItemWriter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.util.List;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_WORKER_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FROM_USER_ID;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_WORKER_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.TO_USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;

/**
 * 실패한 파티션만 첫 실행 때 정해진 범위 그대로 다시 실행되는지 확인한다.
 * 대상 D001~D020, gridSize 4 → 범위 [..D006), [D006, D011), [D011, D016), [D016..]
 */
@SpringBootTest
class DormantPartitionRestartTest extends DormantPartitionTestSupport {

  @Autowired
  @Qualifier(DormantPartitionKeys.JOB_NAME)
  private Job job;

  /** 기본은 실제 동작, 테스트에서만 특정 회원이 든 chunk 에 예외를 주입한다 (테스트마다 자동 reset) */
  @SpyBean
  private DormantUserMoveWriter moveWriter;
  @SpyBean
  private DormantUserFlagWriter flagWriter;

  @Test
  void restart_flagWorkerFailed_rerunsOnlyFailedPartition() throws Exception {
    insertTargets("D", 20);
    JobParameters p = params(System.nanoTime(), 4L);   // 같은 파라미터 = 같은 JobInstance 재시작
    failWhenChunkContains(flagWriter, "D013");

    JobExecution first = run(job, p);
    assertThat(first.getStatus()).isEqualTo(BatchStatus.FAILED);
    for (int i = 1; i <= 20; i++) {
      String userId = String.format("D%03d", i);
      assertThat(restFlagOf(userId)).as(userId).isEqualTo(i >= 11 && i <= 15 ? "N" : "Y");
    }
    assertThat(history(first).getBatchStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(history(first).getResultMessage()).contains("주입 실패");

    Mockito.reset(flagWriter);   // 실제 동작으로 복구
    JobExecution second = run(job, p);

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(second.getJobInstance().getInstanceId()).isEqualTo(first.getJobInstance().getInstanceId());
    assertThat(second.getStepExecutions()).filteredOn(s -> s.getId() != null).extracting(StepExecution::getStepName)
            .containsExactlyInAnyOrder(FLAG_STEP_NAME, FLAG_WORKER_STEP_NAME + ":partition2");
    StepExecution rerun = workers(second, FLAG_WORKER_STEP_NAME).get(0);
    assertThat(rerun.getExecutionContext().getString(FROM_USER_ID)).isEqualTo("D011");
    assertThat(rerun.getExecutionContext().getString(TO_USER_ID)).isEqualTo("D016");
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isEqualTo(20);
    assertThat(history(second).getResultMessage()).endsWith("플래그 갱신 5");
  }

  @Test
  void restart_moveWorkerFailed_rerunsOnlyFailedPartition() throws Exception {
    insertTargets("D", 20);
    JobParameters p = params(System.nanoTime(), 4L);
    failWhenChunkContains(moveWriter, "D003");

    JobExecution first = run(job, p);
    assertThat(first.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(workers(first, FLAG_WORKER_STEP_NAME)).isEmpty();   // Move 실패로 Flag 는 실행되지 않음
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isZero();
    assertThat(slave.queryForObject(
            "SELECT COUNT(*) FROM REST_USER_INFO WHERE USER_ID BETWEEN 'D001' AND 'D005'", Integer.class)).isZero();

    Mockito.reset(moveWriter);
    JobExecution second = run(job, p);

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(workers(second, MOVE_WORKER_STEP_NAME)).extracting(StepExecution::getStepName)
            .containsExactly(MOVE_WORKER_STEP_NAME + ":partition0");
    assertThat(workers(second, FLAG_WORKER_STEP_NAME)).hasSize(4);
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isEqualTo(20);
  }

  @Test
  void restart_targetsChanged_keepsOriginalRanges() throws Exception {
    insertTargets("D", 20);
    JobParameters p = params(System.nanoTime(), 4L);
    failWhenChunkContains(moveWriter, "D003");

    JobExecution first = run(job, p);
    assertThat(first.getStatus()).isEqualTo(BatchStatus.FAILED);

    // 재시작 전에 대상이 바뀜: 뒤쪽 일부가 빠지고 새 대상이 생김
    master.update("DELETE FROM USER_INFO WHERE USER_ID BETWEEN 'D017' AND 'D020'");
    for (int i = 21; i <= 30; i++) {
      insertUser(String.format("D%03d", i), "N", CREATED, OLD_LOGIN);
    }
    Mockito.reset(moveWriter);
    JobExecution second = run(job, p);

    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<StepExecution> moves = workers(second, MOVE_WORKER_STEP_NAME);
    assertThat(moves).extracting(StepExecution::getStepName).containsExactly(MOVE_WORKER_STEP_NAME + ":partition0");
    assertThat(moves.get(0).getExecutionContext().containsKey(FROM_USER_ID)).isFalse();
    assertThat(moves.get(0).getExecutionContext().getString(TO_USER_ID)).isEqualTo("D006");
    // 마지막 범위 [D016..] 는 1차에 이미 완료됐으므로 새 대상은 이번 JobInstance 에서 처리되지 않는다
    assertThat(slave.queryForObject(
            "SELECT COUNT(*) FROM REST_USER_INFO WHERE USER_ID BETWEEN 'D021' AND 'D030'", Integer.class)).isZero();
    assertThat(restFlagOf("D001")).isEqualTo("Y");
  }

  @Test
  void restart_afterPartitionerFailure_eachTargetOnce() throws Exception {
    insertTargets("D", 20);
    JobParameters p = params(System.nanoTime(), 4L);
    // 범위 계산 쿼리가 DB 오류로 실패하는 상황: 대상 테이블을 잠시 숨긴다
    master.execute("ALTER TABLE USER_INFO RENAME TO USER_INFO_HIDDEN");
    JobExecution first;
    try {
      first = run(job, p);
    } finally {
      master.execute("ALTER TABLE USER_INFO_HIDDEN RENAME TO USER_INFO");
    }
    assertThat(first.getStatus()).isEqualTo(BatchStatus.FAILED);
    assertThat(workers(first, MOVE_WORKER_STEP_NAME)).isEmpty();

    JobExecution second = run(job, p);

    // 범위가 없는 워커가 전체를 중복 처리하지 않고, 대상마다 한 번씩만 읽는다
    assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    List<StepExecution> moves = workers(second, MOVE_WORKER_STEP_NAME);
    assertThat(moves).hasSize(4);
    assertThat(moves).extracting(StepExecution::getReadCount).containsOnly(5);
    assertThat(history(second).getTotalCount()).isEqualTo(20);
    assertThat(master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class)).isEqualTo(20);
  }

  /** chunk 에 해당 회원이 있을 때만 예외, 그 외에는 실제 동작 */
  private void failWhenChunkContains(ItemWriter<RestUserInfo> writer, String userId) throws Exception {
    doAnswer(invocation -> {
      List<? extends RestUserInfo> items = invocation.getArgument(0);
      if (items.stream().anyMatch(item -> userId.equals(item.getUserId()))) {
        throw new IllegalStateException("주입 실패");
      }
      return invocation.callRealMethod();
    }).when(writer).write(anyList());
  }
}
