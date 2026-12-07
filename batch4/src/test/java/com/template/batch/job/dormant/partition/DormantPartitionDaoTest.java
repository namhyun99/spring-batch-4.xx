package com.template.batch.job.dormant.partition;

import com.template.batch.dao.master.DormantUserDao;
import com.template.batch.dao.slave.DormantRestUserDao;
import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 파티션 범위 계산·조회 쿼리 검증.
 */
@SpringBootTest
class DormantPartitionDaoTest {

  /** 기준일 2027-01-01 의 1년 전 */
  private static final LocalDateTime CUTOFF = LocalDateTime.of(2026, 1, 1, 0, 0);
  private static final LocalDateTime OLD_LOGIN = LocalDateTime.of(2025, 6, 1, 0, 0);
  private static final LocalDateTime RECENT_LOGIN = LocalDateTime.of(2026, 6, 1, 0, 0);
  private static final LocalDateTime CREATED = LocalDateTime.of(2020, 1, 1, 0, 0);

  @Autowired
  private DormantUserDao dormantUserDao;
  @Autowired
  private DormantRestUserDao dormantRestUserDao;
  @Autowired
  @Qualifier("masterDataSource")
  private DataSource masterDataSource;
  @Autowired
  @Qualifier("slaveDataSource")
  private DataSource slaveDataSource;

  private JdbcTemplate master;
  private JdbcTemplate slave;

  @BeforeEach
  void setUp() {
    master = new JdbcTemplate(masterDataSource);
    slave = new JdbcTemplate(slaveDataSource);
  }

  @AfterEach
  void clear() {
    master.update("DELETE FROM USER_INFO");
    slave.update("DELETE FROM REST_USER_INFO");
  }

  @Test
  void countAndIdAt_targetsOnly() {
    insertTargetsAndOthers();

    assertThat(dormantUserDao.countDormantTargets(CUTOFF)).isEqualTo(5);
    assertThat(dormantUserDao.findDormantTargetIdAt(CUTOFF, 0)).isEqualTo("D001");
    assertThat(dormantUserDao.findDormantTargetIdAt(CUTOFF, 4)).isEqualTo("D005");
    assertThat(dormantUserDao.findDormantTargetIdAt(CUTOFF, 5)).isNull();
  }

  @Test
  void range_halfOpenBounds() {
    insertTargetsAndOthers();

    assertThat(masterRange("D002", "D004")).containsExactly("D002", "D003");
    assertThat(masterRange(null, "D002")).containsExactly("D001");
    assertThat(masterRange("D004", null)).containsExactly("D004", "D005");
    assertThat(masterRange(null, null)).containsExactly("D001", "D002", "D003", "D004", "D005");
    // 빈 문자열 경계: 대상이 0건일 때 쓰는 빈 범위와 전체 범위
    assertThat(masterRange("", "")).isEmpty();
    assertThat(masterRange("", null)).hasSize(5);
  }

  @Test
  void slaveRange_filtersByJobInstance() {
    insertRest("D001", 10L);
    insertRest("D002", 10L);
    insertRest("D003", 10L);
    insertRest("D004", 11L);

    assertThat(dormantRestUserDao.countByJobInstanceId(10L)).isEqualTo(3);
    assertThat(dormantRestUserDao.findUserIdAtByJobInstanceId(10L, 2)).isEqualTo("D003");
    assertThat(dormantRestUserDao.findByJobInstanceIdInRange(10L, "D002", null).stream()
            .map(RestUserInfo::getUserId).collect(Collectors.toList()))
            .containsExactly("D002", "D003");
  }

  private List<String> masterRange(String from, String to) {
    return dormantUserDao.findDormantTargetsInRange(CUTOFF, from, to).stream()
            .map(UserInfo::getUserId).collect(Collectors.toList());
  }

  private void insertTargetsAndOthers() {
    for (int i = 1; i <= 5; i++) {
      insertUser(String.format("D%03d", i), "N", OLD_LOGIN);
    }
    insertUser("R001", "N", RECENT_LOGIN);   // 최근 로그인
    insertUser("Y001", "Y", OLD_LOGIN);      // 이미 휴면
    insertUser("Z001", "N", null);           // 로그인 이력 없음
  }

  private void insertUser(String userId, String restFlag, LocalDateTime lastLogin) {
    master.update("INSERT INTO USER_INFO(USER_ID, REST_FLAG, CREATE_DATE, LAST_LOGIN_DATE) VALUES (?, ?, ?, ?)",
            userId, restFlag, Timestamp.valueOf(CREATED), lastLogin == null ? null : Timestamp.valueOf(lastLogin));
  }

  private void insertRest(String userId, Long jobInstanceId) {
    slave.update("INSERT INTO REST_USER_INFO(USER_ID, CREATE_DATE, JOB_INSTANCE_ID) VALUES (?, ?, ?)",
            userId, Timestamp.valueOf(CREATED), jobInstanceId);
  }
}
