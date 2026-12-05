package com.template.batch.job.dormant;

import lombok.extern.slf4j.Slf4j;
import org.springframework.retry.RetryCallback;
import org.springframework.retry.RetryContext;
import org.springframework.retry.listener.RetryListenerSupport;
import org.springframework.stereotype.Component;

/**
 * 재시도 발생 시 시도 횟수와 예외를 남긴다.
 */
@Slf4j
@Component
public class DormantRetryListener extends RetryListenerSupport {

  @Override
  public <T, E extends Throwable> void onError(RetryContext context, RetryCallback<T, E> callback, Throwable throwable) {
    log.warn("retry. retryCount=[{}], error=[{}]", context.getRetryCount(), throwable.getMessage());
  }
}
