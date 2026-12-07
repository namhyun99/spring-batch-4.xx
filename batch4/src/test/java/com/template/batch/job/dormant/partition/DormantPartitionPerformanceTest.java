package com.template.batch.job.dormant.partition;

import com.template.batch.BatchExecutionKey;
import com.template.batch.entity.type.BatchJobType;
import com.template.batch.job.dormant.DormantUserJobConfig;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 데이터로 1단계 단일 Job 과 파티션 Job 의 처리 시간을 잰다.
 * H2 인메모리 수치는 참고용이며 실제 DB 성능을 대변하지 않는다. 시간은 단언하지 않는다.
 * 기본 테스트 실행에서는 빠진다: ./mvnw -pl batch4 test -Dtest=DormantPartitionPerformanceTest -Dsurefire.excludedGroups=
 */
@Slf4j
@Tag("perf")
@SpringBootTest
class DormantPartitionPerformanceTest extends DormantPartitionTestSupport {

  private static final int USERS = 50_000;
  private static final long GRID_SIZE = 4L;

  @Autowired
  @Qualifier(DormantUserJobConfig.JOB_NAME)
  private Job singleJob;
  @Autowired
  @Qualifier(DormantPartitionKeys.JOB_NAME)
  private Job partitionJob;

  @Test
  void measure_singleVsPartition() throws Exception {
    insertUsersInBatch();
    long singleMs = timed(singleJob, singleJobParams());
    assertThat(dormantCount()).isEqualTo(USERS);

    clearTables();
    insertUsersInBatch();
    long partitionMs = timed(partitionJob, params(System.nanoTime(), GRID_SIZE));
    assertThat(dormantCount()).isEqualTo(USERS);

    log.info("[perf] 휴면 처리 {}명: 단일 {} ms / 파티션(grid {}) {} ms", USERS, singleMs, GRID_SIZE, partitionMs);
  }

  private long timed(Job job, JobParameters params) throws Exception {
    long start = System.nanoTime();
    JobExecution ex = run(job, params);
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
    assertThat(ex.getStatus()).isEqualTo(BatchStatus.COMPLETED);
    return elapsedMs;
  }

  private void insertUsersInBatch() {
    List<Object[]> rows = new ArrayList<>(USERS);
    for (int i = 1; i <= USERS; i++) {
      rows.add(new Object[]{String.format("P%06d", i), "N", Timestamp.valueOf(CREATED), Timestamp.valueOf(OLD_LOGIN)});
    }
    master.batchUpdate("INSERT INTO USER_INFO(USER_ID, REST_FLAG, CREATE_DATE, LAST_LOGIN_DATE) VALUES (?, ?, ?, ?)", rows);
  }

  private int dormantCount() {
    return master.queryForObject("SELECT COUNT(*) FROM USER_INFO WHERE REST_FLAG = 'Y'", Integer.class);
  }

  private JobParameters singleJobParams() {
    return new JobParametersBuilder()
            .addLong("timestamp", System.nanoTime())
            .addString(BatchExecutionKey.JOB_TYPE, BatchJobType.DORMANT.getCode())
            .addString("baseDate", BASE_DATE)
            .toJobParameters();
  }
}
