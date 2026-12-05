package com.template.batch.job.dormant;

import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import org.springframework.batch.item.ItemProcessor;

/**
 * 휴면 대상 회원을 slave 적재용 RestUserInfo 로 변환한다.
 * 이번 JobInstance ID 를 함께 실어 FlagStep 이 이번 적재분만 찾을 수 있게 한다.
 */
public class DormantUserProcessor implements ItemProcessor<UserInfo, RestUserInfo> {

  private final Long jobInstanceId;

  public DormantUserProcessor(Long jobInstanceId) {
    this.jobInstanceId = jobInstanceId;
  }

  @Override
  public RestUserInfo process(UserInfo item) {
    // 가입일보다 이전에 로그인한 기록은 데이터 이상 → skip
    if (item.getCreateDate() != null && item.getLastLoginDate().isBefore(item.getCreateDate())) {
      throw new InvalidUserDataException("마지막 로그인이 가입일보다 이전: " + item.getUserId());
    }

    return RestUserInfo.builder()
            .userId(item.getUserId())
            .createDate(item.getCreateDate())
            .jobInstanceId(jobInstanceId)
            .build();
  }
}
