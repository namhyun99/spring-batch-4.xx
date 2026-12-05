package com.template.batch.job.dormant;

import com.template.batch.entity.slave.RestUserInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DormantUserMoveWriterTest {

  @Autowired
  private DormantUserMoveWriter moveWriter;
  @Autowired
  @Qualifier("slaveTransactionManager")
  private PlatformTransactionManager slaveTransactionManager;
  @Autowired
  @Qualifier("slaveDataSource")
  private DataSource slaveDataSource;

  @AfterEach
  void clear() {
    new JdbcTemplate(slaveDataSource).update("DELETE FROM REST_USER_INFO");
  }

  /**
   * BATCH executor 는 커밋 시점에야 SQL 을 실행한다. 그러면 DB 오류가 재시도 범위 밖에서 터지므로
   * writer 는 write() 안에서 flush 해 오류를 바로 드러내야 한다.
   */
  @Test
  void write_dbError_surfacesInsideWrite() {
    // USER_ID 컬럼(VARCHAR(32))보다 긴 값 → DB 레벨 오류
    RestUserInfo tooLong = RestUserInfo.builder()
            .userId("X123456789012345678901234567890123456789")
            .createDate(LocalDateTime.of(2020, 1, 1, 0, 0))
            .jobInstanceId(1L)
            .build();

    TransactionTemplate tx = new TransactionTemplate(slaveTransactionManager);
    tx.executeWithoutResult(status -> {
      assertThatThrownBy(() -> moveWriter.write(Collections.singletonList(tooLong)))
              .isInstanceOf(DataAccessException.class);
      status.setRollbackOnly();
    });
  }
}
