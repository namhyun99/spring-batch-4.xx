package com.template.batch.job.dormant;

import com.template.batch.entity.master.UserInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.test.MetaDataInstanceFactory;

import static com.template.batch.job.dormant.DormantSkipListener.SKIP_DETAILS;
import static com.template.batch.job.dormant.DormantSkipListener.SKIP_TOTAL;
import static org.assertj.core.api.Assertions.assertThat;

class DormantSkipListenerTest {

  private DormantSkipListener listener;
  private ExecutionContext ctx;

  @BeforeEach
  void setUp() {
    StepExecution stepExecution = MetaDataInstanceFactory.createStepExecution();
    ctx = stepExecution.getExecutionContext();
    listener = new DormantSkipListener();
    listener.beforeStep(stepExecution);
  }

  @Test
  void skipListener_recordsUserIdAndReason() {
    listener.onSkipInProcess(user("U001"), new InvalidUserDataException("사유A"));

    assertThat(ctx.getString(SKIP_DETAILS)).isEqualTo("U001(사유A)");
    assertThat(ctx.getInt(SKIP_TOTAL)).isEqualTo(1);
  }

  @Test
  void skipListener_readSkip_recordsReadPrefix() {
    listener.onSkipInRead(new InvalidUserDataException("읽기 오류"));

    assertThat(ctx.getString(SKIP_DETAILS)).isEqualTo("read(읽기 오류)");
  }

  @Test
  void skipListener_keepsFirst20() {
    for (int i = 1; i <= 25; i++) {
      listener.onSkipInProcess(user(String.format("U%03d", i)), new InvalidUserDataException("r"));
    }

    String details = ctx.getString(SKIP_DETAILS);
    assertThat(details.split(", ")).hasSize(20);
    assertThat(details).startsWith("U001(r)").contains("U020(r)").doesNotContain("U021");
    assertThat(ctx.getInt(SKIP_TOTAL)).isEqualTo(25);
  }

  private UserInfo user(String userId) {
    return UserInfo.builder().userId(userId).build();
  }
}
