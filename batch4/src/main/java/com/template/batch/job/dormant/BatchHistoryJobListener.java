package com.template.batch.job.dormant;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 휴면 Job 실행 이력을 BATCH_HISTORY 에 기록한다.
 * - beforeJob: STARTED 로 1행 insert (jobId 는 먼저 등록된 TemplateJobListener 가 만든다)
 * - afterJob : 종료 시각, 상태, 건수, 결과 메시지 update
 * 이력 기록 실패는 Job 결과에 영향을 주지 않도록 로그만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BatchHistoryJobListener implements JobExecutionListener {

  private final BatchHistoryDao batchHistoryDao;

  @Override
  public void beforeJob(JobExecution jobExecution) {
    try {
      BatchHistory history = new BatchHistory();
      history.setJobId(jobId(jobExecution));
      history.setJobType(jobExecution.getJobParameters().getString(BatchExecutionKey.JOB_TYPE));
      history.setName(jobExecution.getJobInstance().getJobName());
      history.setStartDate(LocalDateTime.now());
      history.setBatchStatus(BatchStatus.STARTED);
      batchHistoryDao.addBatchHistory(history);
    } catch (Exception e) {
      log.error("[{}] 이력 시작 기록 실패", jobExecution.getExecutionContext().get(BatchExecutionKey.JOB_ID), e);
    }
  }

  @Override
  public void afterJob(JobExecution jobExecution) {
    try {
      // 건수는 이번 실행의 MoveStep 기준. 재시작으로 MoveStep 이 생략되면 0 이고, 플래그 갱신 건수로 결과를 보완한다.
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
        Optional<StepExecution> failed = jobExecution.getStepExecutions().stream()
                .filter(s -> s.getStatus() == BatchStatus.FAILED)
                .findFirst();
        String stepName = failed.map(StepExecution::getStepName).orElse(jobExecution.getJobInstance().getJobName());
        String error = failed.map(s -> firstMessage(s.getFailureExceptions()))
                .filter(m -> !m.isEmpty())
                .orElse(firstMessage(jobExecution.getAllFailureExceptions()));
        message = BatchHistoryMessage.failure(stepName, error, total, process, unprocess, flagged, skipDetails, skipTotal);
      }

      BatchHistory history = new BatchHistory();
      history.setJobId(jobId(jobExecution));
      history.setEndDate(LocalDateTime.now());
      history.setTotalCount(total);
      history.setProcessCount(process);
      history.setUnprocessCount(unprocess);
      history.setBatchStatus(jobExecution.getStatus());
      history.setResultCode(jobExecution.getExitStatus().getExitCode());
      history.setResultMessage(message);
      batchHistoryDao.updateResult(history);
    } catch (Exception e) {
      log.error("[{}] 이력 결과 기록 실패", jobExecution.getExecutionContext().get(BatchExecutionKey.JOB_ID), e);
    }
  }

  private String jobId(JobExecution jobExecution) {
    ExecutionContext ctx = jobExecution.getExecutionContext();
    return ctx.getString(BatchExecutionKey.JOB_ID);
  }

  private Optional<StepExecution> findStep(JobExecution jobExecution, String stepName) {
    return jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStepName().equals(stepName))
            .findFirst();
  }

  private String firstMessage(List<Throwable> throwables) {
    if (throwables.isEmpty()) {
      return "";
    }
    // fault-tolerant Step 은 원인 예외를 ExhaustedRetryException 등으로 감싸므로 가장 안쪽 원인을 기록한다
    Throwable t = NestedExceptionUtils.getMostSpecificCause(throwables.get(0));
    return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
  }
}
