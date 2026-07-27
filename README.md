<div align="center">

# BiliScanner

<a href="#中文">中文</a>
&nbsp;&nbsp;|&nbsp;&nbsp;
<a href="#english">English</a>

</div>


---

<a name="中文"></a>

# 中文


## 项目简介

BiliScanner 是一个 Android 应用，用于识别 QQ 和微信中的 Bilibili 小程序分享卡片。

用户可以通过截图识别视频信息，并快速跳转到对应的 Bilibili 视频页面。


## AI Assisted Development

本项目主要借助 AI 工具完成开发。

AI 参与了以下工作：

- 项目架构设计
- 代码生成
- 调试分析
- 单元测试辅助
- 部分功能优化


人工主要负责：

- 功能需求设计
- 项目方向规划
- 功能验证
- 项目整合
- 最终维护


本项目并非完全由人工逐行编写，而是探索 AI 辅助软件开发流程的一次实践。


当前版本仍处于早期测试阶段，稳定性有限。


---

# 功能介绍


## Bilibili 卡片识别

支持识别：

- QQ 中的 Bilibili 小程序卡片
- 微信中的 Bilibili 小程序卡片


## OCR 信息提取

自动分析截图内容，提取：

- 视频标题
- UP 主名称
- BV 号


## 智能解析

项目包含：

- OCR 文本处理
- 卡片区域分析
- 平台识别
- 视频信息解析


## 快速跳转

识别成功后：

- 显示视频信息矩形结果
- 点击结果自动复制 BV 号
- 自动打开 Bilibili 视频页面


---

# 使用方法


## 第一步：准备截图

分别打开：

- QQ
- 微信


找到包含 Bilibili 小程序卡片的聊天记录。

准备对应的截图。


推荐：

- 截取完整卡片区域
- 保证文字清晰
- 避免过多聊天背景


---

## 第二步：设置卡片区域


打开 BiliScanner：

1. 选择 QQ 或微信截图
2. 设置 Bilibili 卡片的顶部边界
3. 设置 Bilibili 卡片的底部边界
4. 保存识别配置


---

## 第三步：授予权限


首次使用需要授予：

- 悬浮窗权限
- 屏幕显示权限
- 文件访问权限


不同 Android 版本可能需要额外权限。


---

## 第四步：开始识别


开启悬浮按钮后：

1. 返回 QQ 或微信
2. 打开包含 Bilibili 卡片的聊天页面
3. 点击悬浮识别按钮
4. 等待识别完成


---

## 第五步：查看结果


识别成功后：

应用会显示包含视频信息的结果区域。


点击识别结果：

- 自动复制 BV 号
- 自动跳转 Bilibili


---

# 技术栈


- Kotlin
- Android
- Jetpack Compose
- Gradle
- OCR
- Computer Vision


---

# 项目结构


主要模块：

- data

  用于定义数据模型：

  - TextBlock
  - BilibiliCard
  - SearchResult


- ocr

  OCR 相关逻辑：

  - OcrEngine
  - OcrParser


- parser

  卡片解析逻辑：

  - LayoutParser
  - BilibiliCardParser


- platform

  平台检测：

  - PlatformDetector


- service

  Android 服务：

  - ScreenCaptureService


---

# 当前状态


Current Version:

v0.x


当前版本不稳定。


已知问题：

- 部分截图可能无法正确识别
- OCR 效果依赖截图质量
- 不同 QQ 和微信版本可能存在兼容问题
- 部分复杂聊天布局可能解析失败


欢迎提交 Issue 和 Pull Request。


---


<a name="english"></a>

# English


## Introduction


BiliScanner is an Android application that recognizes Bilibili mini-program sharing cards from QQ and WeChat screenshots.


It extracts video information and helps users quickly open the corresponding Bilibili video page.


## AI Assisted Development


This project was mainly developed with the assistance of AI tools.


AI was involved in:

- Architecture design
- Code generation
- Debugging
- Unit testing assistance
- Feature optimization


Human work focused on:

- Requirement design
- Project planning
- Validation
- Integration
- Maintenance


This project is an exploration of AI-assisted software development workflow rather than a traditional fully manual coding project.


The current version is still experimental and may be unstable.


---

# Features


## Bilibili Card Recognition


Supported platforms:

- QQ Bilibili mini-program cards
- WeChat Bilibili mini-program cards


## OCR Information Extraction


The application extracts:

- Video title
- Creator name
- BV number


## Intelligent Parsing


The project includes:

- OCR text processing
- Card region analysis
- Platform detection
- Video information parsing


## Quick Navigation


After successful recognition:

- Display video information
- Copy BV number automatically
- Open Bilibili video page automatically


---

# Usage


## Step 1: Prepare Screenshots


Open:

- QQ
- WeChat


Find messages containing Bilibili mini-program cards.


Take screenshots of the cards.


Recommended:

- Capture the complete card
- Keep text clear
- Avoid excessive background content


---

## Step 2: Configure Card Area


Inside BiliScanner:

1. Select QQ or WeChat screenshot
2. Set the top boundary of the card
3. Set the bottom boundary of the card
4. Save configuration


---

## Step 3: Grant Permissions


The application requires:

- Floating window permission
- Screen display permission
- File access permission


Additional permissions may be required depending on Android versions.


---

## Step 4: Start Recognition


After enabling the floating button:

1. Return to QQ or WeChat
2. Open the chat containing Bilibili cards
3. Press the recognition button
4. Wait for processing


---

## Step 5: View Results


After recognition:

The application displays the extracted video information.


Click the result:

- BV number is copied automatically
- Bilibili video page opens automatically


---

# Technology Stack


- Kotlin
- Android
- Jetpack Compose
- Gradle
- OCR
- Computer Vision


---

# Project Structure


Main modules:


- data

  Data models:

  - TextBlock
  - BilibiliCard
  - SearchResult


- ocr

  OCR related logic:

  - OcrEngine
  - OcrParser


- parser

  Card parsing logic:

  - LayoutParser
  - BilibiliCardParser


- platform

  Platform detection:

  - PlatformDetector


- service

  Android services:

  - ScreenCaptureService


---

# Project Status


Current Version:

v0.x


The current version is unstable.


Known issues:

- Some screenshots may fail to recognize
- OCR accuracy depends on screenshot quality
- Compatibility varies between QQ and WeChat versions
- Complex chat layouts may fail parsing


Issues and Pull Requests are welcome.
