package com.template.batch.dao.slave;

import com.template.batch.entity.slave.RestUserInfo;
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
}
