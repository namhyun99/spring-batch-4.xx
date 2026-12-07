package com.template.batch.job.dormant.partition;

import com.template.batch.job.dormant.DormantSkipListener;
import com.template.batch.listener.history.BatchHistorySummary;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.test.MetaDataInstanceFactory;

import java.util.ArrayList;
import java.util.List;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_WORKER_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.JOB_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_WORKER_STEP_NAME;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 건수는 manager Step 의 합산값, skip 내역은 Move 워커들의 컨텍스트를 파티션 이름 순으로 모은다.
 */
class DormantPartitionHistorySummarizerTest {

  private final DormantPartitionHistorySummarizer summarizer = new DormantPartitionHistorySummarizer();

  @Test
  void summarize_completed_usesManagerCounts() {
    JobExecution job = job(BatchStatus.COMPLETED);
    StepExecution move = job.createStepExecution(MOVE_STEP_NAME);
    move.setReadCount(20);
    move.setWriteCount(19);
    move.setProcessSkipCount(1);
    job.createStepExecution(MOVE_WORKER_STEP_NAME + ":partition0");
    skips(job.createStepExecution(MOVE_WORKER_STEP_NAME + ":partition1"), "X001(사유)", 1);
    job.createStepExecution(FLAG_STEP_NAME).setWriteCount(19);

    BatchHistorySummary summary = summarizer.summarize(job);

    assertThat(summary.getTotalCount()).isEqualTo(20);
    assertThat(summary.getProcessCount()).isEqualTo(19);
    assertThat(summary.getUnprocessCount()).isEqualTo(1);
    assertThat(summary.getFileSize()).isZero();
    assertThat(summary.getResultMessage())
            .isEqualTo("처리 20 / 성공 19 / skip 1 / 플래그 갱신 19 | skip: X001(사유)");
  }

  @Test
  void summarize_mergesSkipDetailsAcrossWorkers_upTo20() {
    JobExecution job = job(BatchStatus.COMPLETED);
    StepExecution move = job.createStepExecution(MOVE_STEP_NAME);
    move.setReadCount(30);
    move.setProcessSkipCount(30);
    // 이름순 정렬을 확인하려고 partition1 을 먼저 만든다
    skips(job.createStepExecution(MOVE_WORKER_STEP_NAME + ":partition1"), details("B", 15), 15);
    skips(job.createStepExecution(MOVE_WORKER_STEP_NAME + ":partition0"), details("A", 15), 15);
    job.createStepExecution(FLAG_STEP_NAME);

    String message = summarizer.summarize(job).getResultMessage();

    List<String> expected = new ArrayList<>();
    for (int i = 1; i <= 15; i++) {
      expected.add("A" + i + "(사유)");
    }
    for (int i = 1; i <= 5; i++) {
      expected.add("B" + i + "(사유)");
    }
    assertThat(message).isEqualTo("처리 30 / 성공 0 / skip 30 / 플래그 갱신 0 | skip: "
            + String.join(", ", expected) + " 외 10건");
  }

  @Test
  void summarize_failed_prefixesStepAndError() {
    JobExecution job = job(BatchStatus.FAILED);
    job.createStepExecution(MOVE_STEP_NAME).setReadCount(5);
    StepExecution worker = job.createStepExecution(FLAG_WORKER_STEP_NAME + ":partition2");
    worker.setStatus(BatchStatus.FAILED);
    worker.addFailureException(new IllegalStateException("플래그 실패"));

    String message = summarizer.summarize(job).getResultMessage();

    assertThat(message).startsWith("[").contains("플래그 실패");
  }

  @Test
  void summarize_failedWorker_preferredOverManager() {
    JobExecution job = job(BatchStatus.FAILED);
    job.createStepExecution(MOVE_STEP_NAME).setReadCount(20);
    // manager 가 먼저 FAILED 로 잡히지만 원인은 워커에 있다
    StepExecution manager = job.createStepExecution(FLAG_STEP_NAME);
    manager.setStatus(BatchStatus.FAILED);
    manager.addFailureException(new IllegalStateException("Partition handler returned an unsuccessful step"));
    StepExecution worker = job.createStepExecution(FLAG_WORKER_STEP_NAME + ":partition2");
    worker.setStatus(BatchStatus.FAILED);
    worker.addFailureException(new IllegalStateException("플래그 실패"));

    String message = summarizer.summarize(job).getResultMessage();

    assertThat(message).startsWith("[" + FLAG_WORKER_STEP_NAME + ":partition2] 플래그 실패 | ");
  }

  @Test
  void summarize_moveSkippedOnRestart_zeroCounts() {
    JobExecution job = job(BatchStatus.COMPLETED);
    job.createStepExecution(FLAG_STEP_NAME).setWriteCount(5);

    BatchHistorySummary summary = summarizer.summarize(job);

    assertThat(summary.getTotalCount()).isZero();
    assertThat(summary.getResultMessage()).endsWith("플래그 갱신 5");
  }

  private JobExecution job(BatchStatus status) {
    JobExecution job = MetaDataInstanceFactory.createJobExecution(JOB_NAME, 1L, 1L);
    job.setStatus(status);
    return job;
  }

  private void skips(StepExecution worker, String details, int total) {
    worker.getExecutionContext().putString(DormantSkipListener.SKIP_DETAILS, details);
    worker.getExecutionContext().putInt(DormantSkipListener.SKIP_TOTAL, total);
  }

  /** 워커 하나가 보관하는 상세 (최대 20건 중 count 건) */
  private String details(String prefix, int count) {
    List<String> entries = new ArrayList<>();
    for (int i = 1; i <= count; i++) {
      entries.add(prefix + i + "(사유)");
    }
    return String.join(", ", entries);
  }
}
