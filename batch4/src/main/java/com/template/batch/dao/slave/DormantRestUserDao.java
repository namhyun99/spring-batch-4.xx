package com.template.batch.dao.slave;

import com.template.batch.entity.slave.RestUserInfo;
import org.apache.ibatis.executor.BatchResult;
import org.apache.ibatis.annotations.Flush;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 휴면 회원 처리 Job 전용 slave 쿼리.
 */
@Mapper
public interface DormantRestUserDao {

  /** USER_ID 기준 upsert: 이미 있으면 CREATE_DATE, JOB_INSTANCE_ID 를 갱신한다. */
  int upsert(RestUserInfo item);

  /** 해당 JobInstance 가 적재한 회원 조회, USER_ID 순. 커서 reader 도 같은 query id 를 사용한다. */
  List<RestUserInfo> findByJobInstanceId(@Param("jobInstanceId") Long jobInstanceId);

  RestUserInfo findOne(@Param("userId") String userId);

  /**
   * BATCH executor 에 쌓인 SQL 을 즉시 실행한다.
   * 호출하지 않으면 커밋 시점에야 실행돼 DB 오류가 Step 재시도 범위 밖에서 발생한다.
   */
  @Flush
  List<BatchResult> flush();
}
