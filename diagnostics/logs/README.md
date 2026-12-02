# 日志说明

已脱敏：请求中的 asac / utdid / encryptUserId / address / fromToken 等凭据均为 [REDACTED]。

| 文件 | 内容 |
|---|---|
| record_before_restart.log | 重启前完整运行日志，1300 行，含全部 65 条 body=null 证据 |
| record_full.log | 当前完整日志（含重启后） |
| coin.log | 淘金币任务专属日志 |
| farm.log | 芭芭农场专属日志 |
| error.log | 错误汇总 |
| debug.log | 调试日志（Mtop 响应异常计数） |
| logcat_baseline.txt | 系统日志 40 秒基线，用于证明 mtopsdk 零输出 |

关键检索：

    grep "Mtop状态" record_full.log
    grep "body=null" record_full.log | wc -l
    grep "上次结算待核实" coin.log
