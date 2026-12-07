package com.template.batch.job.dormant.partition;

import com.template.batch.job.dormant.BatchHistoryMessage;
import com.template.batch.job.dormant.DormantSkipListener;
import com.template.batch.listener.history.BatchHistoryFailure;
import com.template.batch.listener.history.BatchHistorySummarizer;
import com.template.batch.listener.history.BatchHistorySummary;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.core.NestedExceptionUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_WORKER_STEP_NAME;

/**
 * 휴면 파티션 Job 이력 요약.
 * - 건수: manager Step 의 StepExecution. PartitionStep 이 워커들의 read/write/skip 건수를 합산해 둔다.
 * - skip 내역: 워커 StepExecutionContext 에만 있으므로 Move 워커들을 파티션 이름 순으로 모아 앞 20건만 남긴다.
 * 재시작으로 Move 가 생략되면 건수는 0 이고 플래그 갱신 건수로 결과를 보완한다(1단계와 같음).
 */
public class DormantPartitionHistorySummarizer implements BatchHistorySummarizer {

  private static final String DETAIL_DELIMITER = ", ";

  @Override
  public BatchHistorySummary summarize(JobExecution jobExecution) {
    Optional<StepExecution> move = findStep(jobExecution, MOVE_STEP_NAME);
    Optional<StepExecution> flag = findStep(jobExecution, FLAG_STEP_NAME);

    int total = move.map(StepExecution::getReadCount).orElse(0);
    int process = move.map(StepExecution::getWriteCount).orElse(0);
    int unprocess = move.map(StepExecution::getSkipCount).orElse(0);
    int flagged = flag.map(StepExecution::getWriteCount).orElse(0);

    List<StepExecution> moveWorkers = moveWorkers(jobExecution);
    String skipDetails = mergeSkipDetails(moveWorkers);
    int skipTotal = moveWorkers.stream()
            .mapToInt(s -> s.getExecutionContext().getInt(DormantSkipListener.SKIP_TOTAL, 0))
            .sum();

    String message;
    if (jobExecution.getStatus() == BatchStatus.COMPLETED) {
      message = BatchHistoryMessage.success(total, process, unprocess, flagged, skipDetails, skipTotal);
    } else {
      // manager Step 은 "Partition handler returned an unsuccessful step" 으로만 실패하므로 원인이 있는 워커를 먼저 쓴다
      Optional<StepExecution> failedWorker = failedWorker(jobExecution);
      String stepName = failedWorker.map(StepExecution::getStepName)
              .orElseGet(() -> BatchHistoryFailure.failedStepName(jobExecution));
      String error = failedWorker.map(DormantPartitionHistorySummarizer::firstMessage)
              .filter(m -> !m.isEmpty())
              .orElseGet(() -> BatchHistoryFailure.error(jobExecution));
      message = BatchHistoryMessage.failure(stepName, error, total, process, unprocess, flagged, skipDetails, skipTotal);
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

  /** 실패한 워커 Step (이름에 파티션 구분자 ':' 가 있음) 중 이름순 첫 번째 */
  private Optional<StepExecution> failedWorker(JobExecution jobExecution) {
    return jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStatus() == BatchStatus.FAILED)
            .filter(s -> s.getStepName().contains(":"))
            .min(Comparator.comparing(StepExecution::getStepName));
  }

  /** 첫 예외의 가장 안쪽 원인 메시지 (fault-tolerant Step 은 원인을 감싸서 던진다) */
  private static String firstMessage(StepExecution stepExecution) {
    List<Throwable> failures = stepExecution.getFailureExceptions();
    if (failures.isEmpty()) {
      return "";
    }
    Throwable cause = NestedExceptionUtils.getMostSpecificCause(failures.get(0));
    return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
  }

  /** 이번 실행의 Move 워커 (이름: dormantPartitionMoveWorkerStep:partition{i}), 이름순 */
  private List<StepExecution> moveWorkers(JobExecution jobExecution) {
    return jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStepName().startsWith(MOVE_WORKER_STEP_NAME + ":"))
            .sorted(Comparator.comparing(StepExecution::getStepName))
            .collect(Collectors.toList());
  }

  /** 워커별 상세를 이어 붙이고 전체에서 앞 MAX_DETAILS 건만 남긴다 */
  private String mergeSkipDetails(List<StepExecution> workers) {
    List<String> entries = new ArrayList<>();
    for (StepExecution worker : workers) {
      ExecutionContext ctx = worker.getExecutionContext();
      String details = ctx.getString(DormantSkipListener.SKIP_DETAILS, "");
      if (!details.isEmpty()) {
        for (String entry : details.split(DETAIL_DELIMITER)) {
          if (entries.size() < DormantSkipListener.MAX_DETAILS) {
            entries.add(entry);
          }
        }
      }
    }
    return String.join(DETAIL_DELIMITER, entries);
  }
}
