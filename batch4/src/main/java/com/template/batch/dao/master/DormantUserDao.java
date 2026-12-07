package com.template.batch.dao.master;

import com.template.batch.entity.master.UserInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 휴면 회원 처리 Job 전용 master 쿼리.
 */
@Mapper
public interface DormantUserDao {

  /**
   * 휴면 대상 조회: REST_FLAG = 'N' 이고 LAST_LOGIN_DATE < cutoff (NULL 제외), USER_ID 순.
   * 커서 reader 도 같은 query id 를 사용한다.
   */
  List<UserInfo> findDormantTargets(@Param("cutoff") LocalDateTime cutoff);

  /** 휴면 대상 건수 (파티션 범위 계산용) */
  long countDormantTargets(@Param("cutoff") LocalDateTime cutoff);

  /** USER_ID 순으로 정렬한 휴면 대상의 offset 번째(0부터) USER_ID. 없으면 null */
  String findDormantTargetIdAt(@Param("cutoff") LocalDateTime cutoff, @Param("offset") long offset);

  /**
   * 범위 안의 휴면 대상 조회: fromUserId &lt;= USER_ID &lt; toUserId (null 인 경계는 조건 생략), USER_ID 순.
   * 파티션 워커의 커서 reader 도 같은 query id 를 사용한다.
   */
  List<UserInfo> findDormantTargetsInRange(@Param("cutoff") LocalDateTime cutoff,
                                           @Param("fromUserId") String fromUserId,
                                           @Param("toUserId") String toUserId);
}
