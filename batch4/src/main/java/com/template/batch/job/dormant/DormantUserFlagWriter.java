package com.template.batch.job.dormant;

import com.template.batch.dao.master.UserInfoDao;
import com.template.batch.entity.slave.RestUserInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * FlagStep writer: master USER_INFO.REST_FLAG 를 'Y' 로 갱신한다 (master 트랜잭션 안에서 실행).
 * 같은 회원을 여러 번 갱신해도 결과가 같으므로 재시작에 안전하다.
 */
@Component
@RequiredArgsConstructor
public class DormantUserFlagWriter implements ItemWriter<RestUserInfo> {

  private final UserInfoDao userInfoDao;

  @Override
  public void write(List<? extends RestUserInfo> items) {
    for (RestUserInfo item : items) {
      userInfoDao.updateFlag(item.getUserId());
    }
  }
}
