package com.template.batch.job.dormant;

import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DormantUserProcessorTest {

  @Test
  void process_mapsUserAndJobInstanceId() throws Exception {
    UserInfo u = UserInfo.builder().userId("D001").restFlag("N")
            .createDate(LocalDateTime.of(2024, 1, 1, 0, 0))
            .lastLoginDate(LocalDateTime.of(2025, 1, 1, 0, 0))
            .build();

    RestUserInfo r = new DormantUserProcessor(7L).process(u);

    assertThat(r.getUserId()).isEqualTo("D001");
    assertThat(r.getCreateDate()).isEqualTo(u.getCreateDate());
    assertThat(r.getJobInstanceId()).isEqualTo(7L);
  }

  @Test
  void process_lastLoginBeforeCreate_throws() {
    // 가입 전에 로그인한 기록 → 데이터 이상
    UserInfo u = UserInfo.builder().userId("D001").restFlag("N")
            .createDate(LocalDateTime.of(2025, 1, 1, 0, 0))
            .lastLoginDate(LocalDateTime.of(2024, 1, 1, 0, 0))
            .build();

    assertThatThrownBy(() -> new DormantUserProcessor(7L).process(u))
            .isInstanceOf(InvalidUserDataException.class)
            .hasMessageContaining("D001");
  }
}
