package com.template.batch.job.dormant;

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

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DormantDaoTest {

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
  void findDormantTargets_selectsOnlyTargets() {
    // cutoff = 2026-01-01 00:00:00 (baseDate 2027-01-01 기준)
    insertUser("D002", "N", LocalDateTime.of(2025, 12, 31, 23, 59, 59));
    insertUser("D001", "N", LocalDateTime.of(2025, 6, 1, 0, 0));
    insertUser("B001", "N", LocalDateTime.of(2026, 1, 1, 0, 0));   // 경계값: 대상 아님
    insertUser("R001", "N", LocalDateTime.of(2026, 6, 1, 0, 0));   // 최근 로그인
    insertUser("Y001", "Y", LocalDateTime.of(2025, 1, 1, 0, 0));   // 이미 휴면
    insertUser("Z001", "N", null);                                  // 로그인 기록 없음

    List<UserInfo> result = dormantUserDao.findDormantTargets(LocalDateTime.of(2026, 1, 1, 0, 0));

    assertThat(result).extracting(UserInfo::getUserId).containsExactly("D001", "D002");
    assertThat(result.get(0).getLastLoginDate()).isEqualTo(LocalDateTime.of(2025, 6, 1, 0, 0));
  }

  @Test
  void upsert_twice_updatesJobInstanceId() {
    LocalDateTime t1 = LocalDateTime.of(2024, 1, 1, 0, 0);
    LocalDateTime t2 = LocalDateTime.of(2024, 2, 1, 0, 0);

    dormantRestUserDao.upsert(RestUserInfo.builder().userId("D001").createDate(t1).jobInstanceId(1L).build());
    dormantRestUserDao.upsert(RestUserInfo.builder().userId("D001").createDate(t2).jobInstanceId(2L).build());

    assertThat(dormantRestUserDao.findOne("D001").getJobInstanceId()).isEqualTo(2L);
    assertThat(dormantRestUserDao.findByJobInstanceId(1L)).isEmpty();
    assertThat(dormantRestUserDao.findByJobInstanceId(2L))
            .extracting(RestUserInfo::getUserId).containsExactly("D001");
  }

  private void insertUser(String userId, String restFlag, LocalDateTime lastLoginDate) {
    master.update("INSERT INTO USER_INFO(USER_ID, REST_FLAG, CREATE_DATE, LAST_LOGIN_DATE) VALUES (?, ?, ?, ?)",
            userId, restFlag, Timestamp.valueOf(LocalDateTime.of(2020, 1, 1, 0, 0)),
            lastLoginDate == null ? null : Timestamp.valueOf(lastLoginDate));
  }
}
