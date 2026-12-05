package com.template.batch.listener.history;

import com.template.batch.BatchExecutionKey;
import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.BatchHistory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.test.MetaDataInstanceFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class BatchHistoryJobListenerTest {

  private BatchHistoryDao dao;
  private JobExecution jobExecution;

  @BeforeEach
  void setUp() {
    dao = mock(BatchHistoryDao.class);
    jobExecution = MetaDataInstanceFactory.createJobExecution("job", 1L, 1L,
            new JobParametersBuilder().addString(BatchExecutionKey.JOB_TYPE, "TE").toJobParameters());
    jobExecution.getExecutionContext().putString(BatchExecutionKey.JOB_ID, "J1");
  }

  @Test
  void beforeJob_insertsStarted() {
    new BatchHistoryJobListener(dao, je -> summary("msg")).beforeJob(jobExecution);

    ArgumentCaptor<BatchHistory> captor = ArgumentCaptor.forClass(BatchHistory.class);
    verify(dao).addBatchHistory(captor.capture());
    BatchHistory h = captor.getValue();
    assertThat(h.getJobId()).isEqualTo("J1");
    assertThat(h.getJobType()).isEqualTo("TE");
    assertThat(h.getName()).isEqualTo("job");
    assertThat(h.getBatchStatus()).isEqualTo(BatchStatus.STARTED);
    assertThat(h.getStartDate()).isNotNull();
  }

  @Test
  void afterJob_updatesFromSummary() {
    jobExecution.setStatus(BatchStatus.COMPLETED);
    jobExecution.setExitStatus(ExitStatus.COMPLETED);

    new BatchHistoryJobListener(dao, je -> summary("msg")).afterJob(jobExecution);

    ArgumentCaptor<BatchHistory> captor = ArgumentCaptor.forClass(BatchHistory.class);
    verify(dao).updateResult(captor.capture());
    BatchHistory h = captor.getValue();
    assertThat(h.getJobId()).isEqualTo("J1");
    assertThat(h.getTotalCount()).isEqualTo(3);
    assertThat(h.getProcessCount()).isEqualTo(2);
    assertThat(h.getUnprocessCount()).isEqualTo(1);
    assertThat(h.getFileSize()).isEqualTo(50);
    assertThat(h.getResultMessage()).isEqualTo("msg");
    assertThat(h.getBatchStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(h.getResultCode()).isEqualTo("COMPLETED");
    assertThat(h.getEndDate()).isNotNull();
  }

  @Test
  void afterJob_truncatesMessageTo4000() {
    StringBuilder longMessage = new StringBuilder();
    for (int i = 0; i < 5000; i++) {
      longMessage.append('x');
    }

    new BatchHistoryJobListener(dao, je -> summary(longMessage.toString())).afterJob(jobExecution);

    ArgumentCaptor<BatchHistory> captor = ArgumentCaptor.forClass(BatchHistory.class);
    verify(dao).updateResult(captor.capture());
    assertThat(captor.getValue().getResultMessage()).hasSize(BatchHistoryJobListener.MAX_MESSAGE_LENGTH);
  }

  @Test
  void afterJob_summarizerThrows_doesNotPropagate() {
    BatchHistoryJobListener listener = new BatchHistoryJobListener(dao, je -> {
      throw new IllegalStateException("요약 실패");
    });

    listener.afterJob(jobExecution);   // 예외가 밖으로 나오지 않아야 한다

    verify(dao, never()).updateResult(any());
  }

  private BatchHistorySummary summary(String message) {
    return BatchHistorySummary.builder()
            .totalCount(3).processCount(2).unprocessCount(1).fileSize(50)
            .resultMessage(message)
            .build();
  }
}
