package com.template.batch.job.trade;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 거래내역 파일 폴더 작업 도우미 (추출·적재 공용).
 */
public final class TradeFiles {

  private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private TradeFiles() {
  }

  /** 폴더 안 파일 중 이름 조건에 맞는 것 (이름 순). 폴더가 없으면 빈 목록 */
  public static List<Path> list(Path dir, Predicate<String> nameFilter) throws IOException {
    if (!Files.isDirectory(dir)) {
      return new java.util.ArrayList<>();
    }
    try (Stream<Path> s = Files.list(dir)) {
      return s.filter(Files::isRegularFile)
              .filter(p -> nameFilter.test(p.getFileName().toString()))
              .sorted()
              .collect(Collectors.toList());
    }
  }

  /** backupDir/{원래이름}.{yyyyMMddHHmmss} 로 옮긴다. 같은 이름이 있으면 _1, _2 … 를 붙인다 */
  public static Path backup(Path file, Path backupDir) throws IOException {
    Files.createDirectories(backupDir);
    String base = file.getFileName() + "." + LocalDateTime.now().format(STAMP);
    Path target = backupDir.resolve(base);
    for (int n = 1; Files.exists(target); n++) {
      target = backupDir.resolve(base + "_" + n);
    }
    return Files.move(file, target);
  }
}
