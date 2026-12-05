package com.template.batch.listener.history;

import org.springframework.batch.core.JobExecution;

/**
 * Job 별 이력 요약. 건수·결과 메시지 계산은 Job 마다 다르므로 Job 이 구현해 리스너에 넘긴다.
 */
@FunctionalInterface
public interface BatchHistorySummarizer {

  BatchHistorySummary summarize(JobExecution jobExecution);
}
