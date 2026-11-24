<template>
  <view class="login-container">
    <!-- 顶部 Logo 区域：纯 CSS 绘制的机器人 -->
    <view class="header">
      <view class="robot-animation">
        <view class="robot-shadow"></view>

        <view class="robot">
          <!-- 头部：显示器造型 -->
          <view class="robot__head">
            <view class="robot__screen">
              <view class="robot__eye"></view>
              <view class="robot__eye"></view>
            </view>
            <view class="robot__gloss"></view>
          </view>

          <!-- 笔记本 -->
          <view class="robot__laptop">
            <view class="robot__laptop-screen">
              <view class="robot__code robot__code--1"></view>
              <view class="robot__code robot__code--2"></view>
              <view class="robot__cursor"></view>
            </view>
            <view class="robot__laptop-base"></view>
          </view>

          <!-- 双手 -->
          <view class="robot__hand robot__hand--left"></view>
          <view class="robot__hand robot__hand--right"></view>
        </view>
      </view>

      <text class="title">极研 AI</text>
      <text class="subtitle">AI 驱动的考研私教平台</text>
    </view>
    
    <!-- 登录表单区域 -->
    <view class="form">
      <view class="panel">
        <input class="input" v-model="form.username" placeholder="请输入用户名" />
        <input class="input" v-model="form.password" type="password" placeholder="请输入密码" />
        <button
          class="btn btn--primary"
          :loading="loading"
          :disabled="loading"
          @click="handleAccountLogin"
        >
          登录
        </button>
      </view>

      <!-- 协议勾选：左边缘与主操作按钮严格左对齐 -->
      <view class="agree" @click="agreed = !agreed">
        <view class="agree__box" :class="{ 'agree__box--on': agreed }">
          <view v-if="agreed" class="agree__tick"></view>
        </view>
        <text class="agree__text">
          我已阅读并同意
          <text class="agree__link" @click.stop="openAgreement('service')">《极研AI 用户服务协议》</text>
          与
          <text class="agree__link" @click.stop="openAgreement('privacy')">《隐私政策》</text>
        </text>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { setToken, backAfterLogin } from '@/utils/auth'
import { request } from '@/utils/request'

const form = ref({
  username: '',
  password: ''
})

/** 是否已勾选隐私协议 */
const agreed = ref(false)

/** 登录请求状态，防止重复提交 */
const loading = ref(false)

/**
 * 协议强校验：未勾选直接 Toast 拦截，不发起任何登录请求
 */
function ensureAgreed(): boolean {
  if (agreed.value) return true
  uni.showToast({ title: '请先阅读并同意用户协议与隐私政策', icon: 'none' })
  return false
}

/** 协议详情（占位，正式上线前替换为协议页或富文本） */
function openAgreement(type: 'service' | 'privacy'): void {
  uni.showModal({
    title: type === 'service' ? '极研AI 用户服务协议' : '隐私政策',
    content: '协议内容待接入，正式上线前请在此处展示完整文本。',
    showCancel: false
  })
}

/**
 * 登录成功统一收尾：写入 Token → 提示 → 回到触发登录的业务页面
 */
function finishLogin(payload: any): void {
  const token = payload?.token || payload?.data?.token
  if (!token) {
    uni.showToast({ title: '登录失败：未获取到令牌', icon: 'none' })
    return
  }
  setToken(token)
  uni.showToast({ title: '登录成功', icon: 'success' })
  // 稍等 Toast 展示完再跳转，避免页面切换把提示截断
  setTimeout(backAfterLogin, 500)
}

/** 账号密码登录：复用 RuoYi 原生登录接口 */
async function handleAccountLogin(): Promise<void> {
  if (!ensureAgreed() || loading.value) return

  if (!form.value.username || !form.value.password) {
    uni.showToast({ title: '请输入账号和密码', icon: 'none' })
    return
  }

  loading.value = true
  try {
    const payload = await request({
      url: '/geekyan/account/login',
      method: 'POST',
      data: { ...form.value },
      auth: false
    })
    finishLogin(payload)
  } catch (e) {
    // 错误提示已在 request 内统一处理
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-container {
  padding: 60rpx 40rpx;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  align-items: center;
  min-height: 100vh;
  background-color: #ffffff;
}

.header {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-top: 40rpx;
  margin-bottom: 48rpx;
}
/* ===== 机器人（纯 CSS 绘制，无图片、无依赖） ===== */
.robot-animation {
  position: relative;
  width: 280rpx;
  height: 250rpx;
  margin-bottom: 20rpx;
}

/* 地面投影 */
.robot-shadow {
  position: absolute;
  left: 50%;
  bottom: 10rpx;
  width: 140rpx;
  height: 16rpx;
  margin-left: -70rpx;
  border-radius: 50%;
  background: rgba(31, 41, 55, 0.1);
  animation: robot-shadow 4s ease-in-out infinite;
}

/* 整体上下浮动 */
.robot {
  position: absolute;
  left: 0;
  top: 0;
  width: 280rpx;
  height: 240rpx;
  animation: robot-bob 4s ease-in-out infinite;
}

/* 头部：灰色显示器，直接坐在笔记本上沿 */
.robot__head {
  position: absolute;
  left: 62rpx;
  top: 0;
  width: 156rpx;
  height: 130rpx;
  border-radius: 24rpx;
  background: linear-gradient(160deg, #e4e7ec 0%, #cfd3da 55%, #b7bcc5 100%);
  box-shadow: 0 12rpx 24rpx rgba(23, 32, 45, 0.16);
  transform-origin: 50% 100%;
  animation: robot-tilt 4s ease-in-out infinite;
}

/* 黑色屏幕 */
.robot__screen {
  position: absolute;
  left: 13rpx;
  top: 15rpx;
  right: 13rpx;
  bottom: 15rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 15rpx;
  background: #10151c;
  box-shadow: inset 0 5rpx 12rpx rgba(0, 0, 0, 0.6);
  animation: robot-screen-glow 3.2s ease-in-out infinite;
}

/* 菱形白眼睛 */
.robot__eye {
  width: 26rpx;
  height: 26rpx;
  margin: 0 15rpx;
  border-radius: 7rpx;
  background: #ffffff;
  box-shadow: 0 0 14rpx rgba(255, 255, 255, 0.55);
  transform: rotate(45deg);
  animation: robot-blink 5s ease-in-out infinite;
}

/* 头部左上角高光 */
.robot__gloss {
  position: absolute;
  left: 20rpx;
  top: 6rpx;
  width: 36rpx;
  height: 8rpx;
  border-radius: 8rpx;
  background: rgba(255, 255, 255, 0.5);
  transform: rotate(-20deg);
}

/* 笔记本 */
.robot__laptop {
  position: absolute;
  left: 46rpx;
  top: 128rpx;
  width: 188rpx;
}

.robot__laptop-screen {
  width: 152rpx;
  height: 56rpx;
  padding: 14rpx 18rpx;
  border-radius: 10rpx 10rpx 6rpx 6rpx;
  background: linear-gradient(155deg, #1e6349 0%, #154a36 55%, #103a2a 100%);
  box-shadow: 0 8rpx 18rpx rgba(16, 58, 42, 0.32);
  transform: rotate(-3deg);
}

.robot__code {
  height: 7rpx;
  margin-bottom: 9rpx;
  border-radius: 4rpx;
  background: rgba(126, 226, 183, 0.85);
}

.robot__code--1 {
  width: 78rpx;
}

.robot__code--2 {
  width: 110rpx;
  opacity: 0.6;
}

.robot__cursor {
  width: 9rpx;
  height: 12rpx;
  border-radius: 2rpx;
  background: #8ff0c4;
  animation: robot-cursor 1.1s steps(1) infinite;
}

.robot__laptop-base {
  width: 200rpx;
  height: 14rpx;
  margin: -2rpx 0 0 -6rpx;
  border-radius: 4rpx 4rpx 8rpx 8rpx;
  background: linear-gradient(180deg, #2a7358 0%, #14452f 100%);
  box-shadow: 0 8rpx 16rpx rgba(16, 58, 42, 0.28);
}

/* 双手扶在笔记本两侧 */
.robot__hand {
  position: absolute;
  top: 162rpx;
  width: 36rpx;
  height: 24rpx;
  border-radius: 10rpx;
  background: linear-gradient(180deg, #e8ebef 0%, #c4c9d1 100%);
  box-shadow: 0 4rpx 10rpx rgba(23, 32, 45, 0.14);
}

.robot__hand--left {
  left: 34rpx;
  transform: rotate(9deg);
}

.robot__hand--right {
  left: 210rpx;
  transform: rotate(-9deg);
}

@keyframes robot-bob {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-10rpx);
  }
}

@keyframes robot-shadow {
  0%,
  100% {
    transform: scaleX(1);
    opacity: 0.9;
  }
  50% {
    transform: scaleX(0.82);
    opacity: 0.55;
  }
}

@keyframes robot-tilt {
  0%,
  100% {
    transform: rotate(-6deg);
  }
  50% {
    transform: rotate(-2deg);
  }
}

@keyframes robot-blink {
  0%,
  90%,
  100% {
    transform: rotate(45deg) scaleY(1);
  }
  93%,
  96% {
    transform: rotate(45deg) scaleY(0.12);
  }
}

@keyframes robot-screen-glow {
  0%,
  100% {
    box-shadow: inset 0 5rpx 12rpx rgba(0, 0, 0, 0.6);
  }
  50% {
    box-shadow: inset 0 5rpx 12rpx rgba(0, 0, 0, 0.6), 0 0 20rpx rgba(43, 164, 113, 0.22);
  }
}

@keyframes robot-cursor {
  0%,
  50% {
    opacity: 1;
  }
  51%,
  100% {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .robot,
  .robot__head,
  .robot__eye,
  .robot__screen,
  .robot-shadow,
  .robot__cursor {
    animation: none;
  }
}

.title {
  font-size: 48rpx;
  font-weight: bold;
  color: #333333;
  margin-bottom: 16rpx;
}

.subtitle {
  font-size: 28rpx;
  color: #999999;
}

/* 表单容器：限制最大宽度并居中，避免宽屏拉伸 */
.form {
  width: 100%;
  max-width: 400px;
  margin: 0 auto;
}

/* 表单面板 */
.panel {
  width: 100%;
}

/* 隐私协议勾选行：左边缘与主按钮左边缘对齐 */
.agree {
  display: flex;
  align-items: flex-start;
  margin-top: 28rpx;
}

.agree__box {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32rpx;
  height: 32rpx;
  margin-top: 4rpx;
  margin-right: 14rpx;
  border: 2rpx solid #d5d8de;
  border-radius: 8rpx;
  background-color: #ffffff;
  transition: background-color 0.2s, border-color 0.2s;
}

.agree__box--on {
  border-color: #2ba471;
  background-color: #2ba471;
}

.agree__tick {
  width: 10rpx;
  height: 17rpx;
  border-right: 3rpx solid #ffffff;
  border-bottom: 3rpx solid #ffffff;
  transform: rotate(45deg) translate(-1rpx, -1rpx);
}

.agree__text {
  flex: 1;
  font-size: 24rpx;
  line-height: 40rpx;
  color: #9ca3af;
}

.agree__link {
  color: #2ba471;
}

.input {
  height: 90rpx;
  background-color: #f5f6f8;
  border-radius: 12rpx;
  padding: 0 30rpx;
  margin-bottom: 30rpx;
  font-size: 30rpx;
}

/* 主操作按钮：与协议勾选框左边缘严格对齐（两者都贴表单左边界） */
.btn {
  width: 100%;
  height: 90rpx;
  padding: 0;
  border-radius: 12rpx;
  font-size: 32rpx;
  line-height: 90rpx;
  color: #ffffff;
}

.btn--primary {
  background-color: #409eff;
}
</style>