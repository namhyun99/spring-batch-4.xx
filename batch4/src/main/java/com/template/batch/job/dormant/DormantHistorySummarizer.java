package com.template.batch.job.dormant;

import com.template.batch.listener.history.BatchHistoryFailure;
import com.template.batch.listener.history.BatchHistorySummarizer;
import com.template.batch.listener.history.BatchHistorySummary;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;

import java.util.Optional;

/**
 * 휴면 Job 이력 요약.
 * 건수는 이번 실행의 MoveStep 기준. 재시작으로 MoveStep 이 생략되면 0 이고, 플래그 갱신 건수로 결과를 보완한다.
 */
public class DormantHistorySummarizer implements BatchHistorySummarizer {

  @Override
  public BatchHistorySummary summarize(JobExecution jobExecution) {
    Optional<StepExecution> move = findStep(jobExecution, DormantUserJobConfig.MOVE_STEP_NAME);
    Optional<StepExecution> flag = findStep(jobExecution, DormantUserJobConfig.FLAG_STEP_NAME);

    int total = move.map(StepExecution::getReadCount).orElse(0);
    int process = move.map(StepExecution::getWriteCount).orElse(0);
    int unprocess = move.map(StepExecution::getSkipCount).orElse(0);
    int flagged = flag.map(StepExecution::getWriteCount).orElse(0);
    String skipDetails = move.map(s -> s.getExecutionContext().getString(DormantSkipListener.SKIP_DETAILS, "")).orElse("");
    int skipTotal = move.map(s -> s.getExecutionContext().getInt(DormantSkipListener.SKIP_TOTAL, 0)).orElse(0);

    String message;
    if (jobExecution.getStatus() == BatchStatus.COMPLETED) {
      message = BatchHistoryMessage.success(total, process, unprocess, flagged, skipDetails, skipTotal);
    } else {
      message = BatchHistoryMessage.failure(BatchHistoryFailure.failedStepName(jobExecution),
              BatchHistoryFailure.error(jobExecution), total, process, unprocess, flagged, skipDetails, skipTotal);
    }

    return BatchHistorySummary.builder()
            .totalCount(total)
            .processCount(process)
            .unprocessCount(unprocess)
            .fileSize(0)
            .resultMessage(message)
            .build();
  }

  private Optional<StepExecution> findStep(JobExecution jobExecution, String stepName) {
    return jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStepName().equals(stepName))
            .findFirst();
  }
}
