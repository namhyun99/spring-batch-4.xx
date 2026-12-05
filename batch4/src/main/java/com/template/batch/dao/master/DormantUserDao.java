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
}
