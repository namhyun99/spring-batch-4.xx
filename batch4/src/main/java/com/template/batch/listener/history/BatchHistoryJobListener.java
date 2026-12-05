package com.template.batch.listener.history;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;

import java.time.LocalDateTime;

/**
 * Job 실행 이력을 BATCH_HISTORY 에 기록한다. Job 마다 요약기를 넘겨 생성한다(빈이 아님).
 * - beforeJob: STARTED 로 1행 insert (jobId 는 먼저 등록된 TemplateJobListener 가 만든다)
 * - afterJob : 요약기 결과로 종료 시각·상태·건수·파일 크기·결과 메시지 update
 * 이력 기록 실패는 Job 결과에 영향을 주지 않도록 로그만 남긴다.
 */
@Slf4j
public class BatchHistoryJobListener implements JobExecutionListener {

  /** RESULT_MESSAGE 컬럼 크기 */
  public static final int MAX_MESSAGE_LENGTH = 4000;

  private final BatchHistoryDao batchHistoryDao;
  private final BatchHistorySummarizer summarizer;

  public BatchHistoryJobListener(BatchHistoryDao batchHistoryDao, BatchHistorySummarizer summarizer) {
    this.batchHistoryDao = batchHistoryDao;
    this.summarizer = summarizer;
  }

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
      BatchHistorySummary summary = summarizer.summarize(jobExecution);

      BatchHistory history = new BatchHistory();
      history.setJobId(jobId(jobExecution));
      history.setEndDate(LocalDateTime.now());
      history.setTotalCount(summary.getTotalCount());
      history.setProcessCount(summary.getProcessCount());
      history.setUnprocessCount(summary.getUnprocessCount());
      history.setFileSize(summary.getFileSize());
      history.setBatchStatus(jobExecution.getStatus());
      history.setResultCode(jobExecution.getExitStatus().getExitCode());
      history.setResultMessage(truncate(summary.getResultMessage()));
      batchHistoryDao.updateResult(history);
    } catch (Exception e) {
      log.error("[{}] 이력 결과 기록 실패", jobExecution.getExecutionContext().get(BatchExecutionKey.JOB_ID), e);
    }
  }

  private String jobId(JobExecution jobExecution) {
    return jobExecution.getExecutionContext().getString(BatchExecutionKey.JOB_ID);
  }

  private String truncate(String message) {
    if (message == null) {
      return null;
    }
    return message.length() > MAX_MESSAGE_LENGTH ? message.substring(0, MAX_MESSAGE_LENGTH) : message;
  }
}
