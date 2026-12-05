package com.template.batch.dao.master;

import com.template.batch.entity.master.BatchHistory;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BatchHistoryDao {

  BatchHistory findOne(@Param("jobId") String jobId);

  int addBatchHistory(BatchHistory batchHistory);

  int upsertBatchHistory(BatchHistory batchHistory);

  /** Job 종료 후 종료 시각·건수·상태·결과 메시지 갱신 */
  int updateResult(BatchHistory batchHistory);

  int deleteBatchHistory(@Param("jobId") String jobId);
}
