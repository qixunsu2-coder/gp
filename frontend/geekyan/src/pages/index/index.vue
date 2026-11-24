<template>
  <view class="page">
    <view class="hero">
      <text class="hero__title">极研 AI</text>
      <text class="hero__desc">{{ logged ? '已登录' : '未登录' }}</text>
    </view>

    <view class="card">
      <text class="card__title">当前阶段</text>
      <text class="card__desc">前后端登录闭环已完成，其他功能将从零开始开发。</text>
    </view>

    <button class="btn" @click="logout">退出登录</button>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { clearToken, isLoggedIn } from '@/utils/auth'

const logged = ref(false)

// 未登录直接回登录页，保证这里是登录后的唯一入口
onShow(() => {
  logged.value = isLoggedIn()
  if (!logged.value) uni.reLaunch({ url: '/pages/login' })
})

function logout(): void {
  clearToken()
  uni.reLaunch({ url: '/pages/login' })
}
</script>

<style scoped>
.page {
  padding: 60rpx 40rpx;
  min-height: 100vh;
  box-sizing: border-box;
  background-color: #f7faf8;
}

.hero {
  display: flex;
  flex-direction: column;
  margin-bottom: 48rpx;
}

.hero__title {
  font-size: 48rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 12rpx;
}

.hero__desc {
  font-size: 26rpx;
  color: #9ca3af;
}

.card {
  padding: 36rpx 32rpx;
  margin-bottom: 48rpx;
  border-radius: 20rpx;
  background-color: #ffffff;
  box-shadow: 0 8rpx 24rpx rgba(23, 32, 45, 0.06);
}

.card__title {
  display: block;
  font-size: 32rpx;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 10rpx;
}

.card__desc {
  display: block;
  font-size: 24rpx;
  line-height: 36rpx;
  color: #9ca3af;
}

.btn {
  width: 100%;
  height: 90rpx;
  border-radius: 12rpx;
  font-size: 32rpx;
  line-height: 90rpx;
  color: #ffffff;
  background-color: #409eff;
}
</style>
