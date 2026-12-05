package com.template.batch.job.dormant;

import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.ItemProcessListener;
import org.springframework.batch.core.ItemReadListener;
import org.springframework.batch.core.ItemWriteListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MoveStep 의 건별 처리 흐름(Read → Process → Write)을 debug 로그로 남긴다.
 */
@Slf4j
@Component
public class DormantItemLogListener implements ItemReadListener<UserInfo>,
        ItemProcessListener<UserInfo, RestUserInfo>, ItemWriteListener<RestUserInfo> {

  @Override
  public void beforeRead() {
  }

  @Override
  public void afterRead(UserInfo item) {
    log.debug("read. userId=[{}]", item.getUserId());
  }

  @Override
  public void onReadError(Exception ex) {
    log.debug("read error. msg=[{}]", ex.getMessage());
  }

  @Override
  public void beforeProcess(UserInfo item) {
  }

  @Override
  public void afterProcess(UserInfo item, RestUserInfo result) {
    log.debug("processed. userId=[{}]", item.getUserId());
  }

  @Override
  public void onProcessError(UserInfo item, Exception e) {
    log.debug("process error. userId=[{}], msg=[{}]", item.getUserId(), e.getMessage());
  }

  @Override
  public void beforeWrite(List<? extends RestUserInfo> items) {
  }

  @Override
  public void afterWrite(List<? extends RestUserInfo> items) {
    log.debug("written. count=[{}]", items.size());
  }

  @Override
  public void onWriteError(Exception exception, List<? extends RestUserInfo> items) {
    log.debug("write error. count=[{}], msg=[{}]", items.size(), exception.getMessage());
  }
}
