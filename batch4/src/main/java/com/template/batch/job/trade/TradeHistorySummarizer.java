package com.template.batch.job.trade;

import com.template.batch.listener.history.BatchHistoryFailure;
import com.template.batch.listener.history.BatchHistorySummarizer;
import com.template.batch.listener.history.BatchHistorySummary;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.item.ExecutionContext;

/**
 * 거래내역 Job 이력 요약 (추출·적재 공용).
 * 완료 시 건수는 JobExecutionContext 의 전체 건수를 쓴다 — 재시작한 Step 의 writeCount 는 재시작 이후분만 세기 때문.
 * 완료 전에 마무리 단계(추출: F 합계 대조, 적재: 검증)가 전체 건수를 확인한다.
 */
public class TradeHistorySummarizer implements BatchHistorySummarizer {

  /** 실패 시 처리 건수를 볼 chunk Step 이름 */
  private final String workStepName;

  public TradeHistorySummarizer(String workStepName) {
    this.workStepName = workStepName;
  }

  @Override
  public BatchHistorySummary summarize(JobExecution jobExecution) {
    ExecutionContext ctx = jobExecution.getExecutionContext();
    long total = ctx.getLong(TradeExecutionKey.TOTAL_COUNT, 0L);

    if (jobExecution.getStatus() == BatchStatus.COMPLETED) {
      long size = ctx.getLong(TradeExecutionKey.FILE_SIZE, 0L);
      return BatchHistorySummary.builder()
              .totalCount((int) total)
              .processCount((int) total)
              .unprocessCount(0)
              .fileSize((int) Math.min(size, Integer.MAX_VALUE))
              .resultMessage(String.format("파일 %d개 / 건수 %d / 합계 %d",
                      ctx.getInt(TradeExecutionKey.FILE_COUNT, 0), total, ctx.getLong(TradeExecutionKey.TOTAL_SUM, 0L)))
              .build();
    }

    int written = jobExecution.getStepExecutions().stream()
            .filter(s -> s.getStepName().equals(workStepName))
            .mapToInt(StepExecution::getWriteCount)
            .sum();
    return BatchHistorySummary.builder()
            .totalCount((int) total)
            .processCount(written)
            .unprocessCount(0)
            .fileSize(0)
            .resultMessage(BatchHistoryFailure.describe(jobExecution))
            .build();
  }
}
