package com.template.batch.job.dormant;

import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.SkipListener;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.StepExecutionListener;
import org.springframework.batch.item.ExecutionContext;

/**
 * skip 된 회원과 사유를 StepExecutionContext 에 누적한다.
 * ExecutionContext 는 chunk 마다 DB 에 저장되므로 앞 20건과 전체 건수만 보관한다.
 * StepExecution 을 필드로 잡으므로 Step 마다 새 인스턴스를 만들어 쓴다.
 */
@Slf4j
public class DormantSkipListener implements SkipListener<UserInfo, RestUserInfo>, StepExecutionListener {

  public static final String SKIP_DETAILS = "dormant.skipDetails";
  public static final String SKIP_TOTAL = "dormant.skipTotal";
  public static final int MAX_DETAILS = 20;

  private StepExecution stepExecution;

  @Override
  public void beforeStep(StepExecution stepExecution) {
    this.stepExecution = stepExecution;
  }

  @Override
  public ExitStatus afterStep(StepExecution stepExecution) {
    return null;   // 종료 상태는 바꾸지 않는다
  }

  @Override
  public void onSkipInRead(Throwable t) {
    // read 단계에서는 item 이 없으므로 예외 메시지만 기록
    record("read", t);
  }

  @Override
  public void onSkipInProcess(UserInfo item, Throwable t) {
    record(item.getUserId(), t);
  }

  @Override
  public void onSkipInWrite(RestUserInfo item, Throwable t) {
    record(item.getUserId(), t);
  }

  private void record(String key, Throwable t) {
    log.warn("skip. key=[{}], reason=[{}]", key, t.getMessage());

    ExecutionContext ctx = stepExecution.getExecutionContext();
    int total = ctx.getInt(SKIP_TOTAL, 0) + 1;
    ctx.putInt(SKIP_TOTAL, total);

    if (total <= MAX_DETAILS) {
      String details = ctx.getString(SKIP_DETAILS, "");
      String entry = key + "(" + t.getMessage() + ")";
      ctx.putString(SKIP_DETAILS, details.isEmpty() ? entry : details + ", " + entry);
    }
  }
}
