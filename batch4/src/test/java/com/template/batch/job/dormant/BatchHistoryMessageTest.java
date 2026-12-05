package com.template.batch.job.dormant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BatchHistoryMessageTest {

  @Test
  void success_withoutSkip() {
    assertThat(BatchHistoryMessage.success(3, 3, 0, 3, "", 0))
            .isEqualTo("처리 3 / 성공 3 / skip 0 / 플래그 갱신 3");
  }

  @Test
  void success_withSkip_withinDetails() {
    assertThat(BatchHistoryMessage.success(3, 2, 1, 2, "X001(이상)", 1))
            .isEqualTo("처리 3 / 성공 2 / skip 1 / 플래그 갱신 2 | skip: X001(이상)");
  }

  @Test
  void success_withSkip_over20() {
    assertThat(BatchHistoryMessage.success(30, 5, 25, 5, "U001(a), U002(b)", 25))
            .isEqualTo("처리 30 / 성공 5 / skip 25 / 플래그 갱신 5 | skip: U001(a), U002(b) 외 23건");
  }

  @Test
  void failure_prefixesStepAndError() {
    assertThat(BatchHistoryMessage.failure("dormantUserMoveStep", "쓰기 실패", 0, 0, 0, 0, "", 0))
            .isEqualTo("[dormantUserMoveStep] 쓰기 실패 | 처리 0 / 성공 0 / skip 0 / 플래그 갱신 0");
  }

  @Test
  void message_truncatedTo4000() {
    StringBuilder error = new StringBuilder();
    for (int i = 0; i < 5000; i++) {
      error.append('x');
    }

    String message = BatchHistoryMessage.failure("step", error.toString(), 0, 0, 0, 0, "", 0);

    assertThat(message).hasSize(BatchHistoryMessage.MAX_LENGTH);
  }
}
