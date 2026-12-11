# DHU‑Fix｜东华校园智能报修与工单协同管理系统
> Java 期末大作业｜四人小组项目｜版本 v1.0

## 项目简介
针对高校校园设施故障报修，实现完整报修业务闭环：用户报修、审核、**加权自动派单/抢单**、维修执行、物料库存管理、验收评价、SLA超时监控、操作审计与数据看板。

> 本项目为课程作业，非东华大学线上真实系统。

## 技术栈
**后端**
Java17, SpringBoot3.x, Spring Security+JWT, MyBatis‑Plus + Mapper XML, Spring AOP, Spring Task
MySQL8, Redis, Redisson, 本地私有文件存储（Java NIO）

**前端**
Vue3 + TypeScript + Vite + Element Plus + Pinia + Axios + ECharts

## 四人分工（初始规划，以实际为准，各占25%）
- **M1：系统架构与安全服务**：脚手架、认证授权、JWT、字典、本地私有文件存储、Redis缓存限流
- **M2：报修工单与智能调度**：工单状态机、加权派单策略、抢单、Redisson并发锁
- **M3：维修执行与物料库存**：维修记录、物料领用出库退库、库存事务与流水
- **M4：验收评价与自动化运维**：验收返修、AOP审计、SLA超时任务、站内通知、统计看板

> 详细设计文档见 [系统设计与四人开发分工](./DHU-Fix-系统设计与四人开发分工.md)

## 目录说明

开发、部署配置、健康检查及OpenAPI访问方式见[运行说明](docs/development-and-deployment.md)。当前实现与测试边界见[M1交付记录](docs/m1-delivery-record.md)。
