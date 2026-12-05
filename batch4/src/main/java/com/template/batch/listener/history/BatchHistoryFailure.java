package com.template.batch.listener.history;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.core.NestedExceptionUtils;

import java.util.List;
import java.util.Optional;

/**
 * 실패한 Job 의 "[실패 Step] 원인" 문구를 만든다.
 */
public final class BatchHistoryFailure {

  private BatchHistoryFailure() {
  }

  /** "[{실패 Step 이름}] {가장 안쪽 원인 메시지}" — FAILED Step 이 없으면 Job 이름을 쓴다 */
  public static String describe(JobExecution jobExecution) {
    return "[" + failedStepName(jobExecution) + "] " + error(jobExecution);
  }

  public static String failedStepName(JobExecution jobExecution) {
    return failedStep(jobExecution)
            .map(StepExecution::getStepName)
            .orElse(jobExecution.getJobInstance().getJobName());
  }

  /** 실패 Step 의 첫 예외 메시지, 없으면 Job 의 첫 예외 메시지 */
  public static String error(JobExecution jobExecution) {
    return failedStep(jobExecution)
            .map(s -> firstMessage(s.getFailureExceptions()))
            .filter(m -> !m.isEmpty())
            .orElse(firstMessage(jobExecution.getAllFailureExceptions()));
  }

  private static Optional<StepExecution> failedStep(JobExecution jobExecution) {
    return jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStatus() == BatchStatus.FAILED)
            .findFirst();
  }

  private static String firstMessage(List<Throwable> throwables) {
    if (throwables.isEmpty()) {
      return "";
    }
    // fault-tolerant Step 은 원인 예외를 ExhaustedRetryException 등으로 감싸므로 가장 안쪽 원인을 기록한다
    Throwable t = NestedExceptionUtils.getMostSpecificCause(throwables.get(0));
    return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
  }
}
