package com.template.batch.job.dormant;

import com.template.batch.dao.slave.DormantRestUserDao;
import com.template.batch.entity.slave.RestUserInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MoveStep writer: 휴면 대상을 slave REST_USER_INFO 에 upsert 한다 (slave 트랜잭션 안에서 실행).
 */
@Component
@RequiredArgsConstructor
public class DormantUserMoveWriter implements ItemWriter<RestUserInfo> {

  private final DormantRestUserDao dormantRestUserDao;

  @Override
  public void write(List<? extends RestUserInfo> items) {
    for (RestUserInfo item : items) {
      dormantRestUserDao.upsert(item);
    }
    // write() 안에서 실행해야 일시적 DB 오류가 retry 대상이 된다 (BATCH executor 는 커밋 때 실행)
    dormantRestUserDao.flush();
  }
}
