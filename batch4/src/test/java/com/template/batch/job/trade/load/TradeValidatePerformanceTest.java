package com.template.batch.job.trade.load;

import com.template.batch.BatchExecutionKey;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeTestSupport;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 100만 줄(200파일 × D 5000) 검증 시간과 거래번호 중복 확인용 집합의 메모리를 잰다.
 * 기본 테스트 실행에서는 빠진다: ./mvnw -pl batch4 test -Dtest=TradeValidatePerformanceTest -Dsurefire.excludedGroups=
 */
@Slf4j
@Tag("perf")
@SpringBootTest
class TradeValidatePerformanceTest extends TradeTestSupport {

  private static final String TRADE_DATE = "2026-12-04";
  private static final LocalDate DATE = LocalDate.parse(TRADE_DATE);
  private static final int FILES = 200;
  private static final int PER_FILE = 5000;

  @Autowired
  @Qualifier(TradeLoadJobConfig.JOB_NAME)
  private Job job;
  @Autowired
  private JobLauncher jobLauncher;
  @Autowired
  private JobRepository jobRepository;

  @Test
  void validate_oneMillionLines() throws Exception {
    int[] counts = new int[FILES];
    Arrays.fill(counts, PER_FILE);
    List<Path> inboxFiles = writeInboxFiles(DATE, counts);
    Path workDir = TradeLoadFiles.workDir(properties, DATE);
    Files.createDirectories(workDir);
    for (Path file : inboxFiles) {
      Files.move(file, workDir.resolve(file.getFileName()));
    }
    List<Path> files = TradeLoadFiles.list(workDir, DATE);
    ExecutionContext jobContext = new ExecutionContext();
    // launchStep 은 Job 리스너를 거치지 않으므로 TemplateJobListener 가 넣어 주는 jobId 를 직접 넣는다
    jobContext.putString(BatchExecutionKey.JOB_ID, "PERF-VALIDATE");
    jobContext.putString(TradeExecutionKey.FILE_LIST, TradeLoadFiles.describe(files));
    jobContext.putInt(TradeExecutionKey.FILE_COUNT, files.size());

    JobLauncherTestUtils utils = new JobLauncherTestUtils();
    utils.setJob(job);
    utils.setJobLauncher(jobLauncher);
    utils.setJobRepository(jobRepository);

    long start = System.nanoTime();
    JobExecution ex = utils.launchStep(TradeLoadJobConfig.VALIDATE_STEP, params(TRADE_DATE, BatchJobType.TRADE_LOAD), jobContext);
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;

    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    assertThat(ex.getExecutionContext().getLong(TradeExecutionKey.TOTAL_COUNT)).isEqualTo((long) FILES * PER_FILE);
    log.info("[perf] 검증 {}줄({}파일): {} ms", (long) FILES * (PER_FILE + 2), FILES, elapsedMs);

    // 거래번호 중복 확인 집합 크기 (검증 reader 와 같은 HashSet<String>)
    Runtime rt = Runtime.getRuntime();
    System.gc();
    long before = rt.totalMemory() - rt.freeMemory();
    Set<String> tradeNos = new HashSet<>();
    for (int i = 1; i <= FILES * PER_FILE; i++) {
      tradeNos.add(tradeNo(i));
    }
    System.gc();
    long after = rt.totalMemory() - rt.freeMemory();
    assertThat(tradeNos).hasSize(FILES * PER_FILE);
    log.info("[perf] 거래번호 {}건 집합: 약 {} MB (최대 힙 {} MB)",
            tradeNos.size(), (after - before) / (1024 * 1024), rt.maxMemory() / (1024 * 1024));
  }
}
