const API_BASE = import.meta.env.VITE_API_BASE || '/api'

function wait(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}

async function request(path, options = {}) {
  const { retries = 0, ...fetchOptions } = options
  let response
  for (let attempt = 0; attempt <= retries; attempt += 1) {
    try {
      response = await fetch(`${API_BASE}${path}`, {
        headers: { 'Content-Type': 'application/json', ...(fetchOptions.headers || {}) },
        ...fetchOptions
      })
      break
    } catch (error) {
      if (attempt >= retries) {
        const message = error instanceof TypeError
          ? 'Java 服务连接暂时中断，请检查健康诊断后重试'
          : (error?.message || '请求失败')
        throw new Error(message, { cause: error })
      }
      await wait(300 * (attempt + 1))
    }
  }
  const text = await response.text()
  let payload = {}
  try { payload = text ? JSON.parse(text) : {} } catch { payload = { raw: text } }
  if (!response.ok) {
    const error = new Error(payload.message || payload.error || `HTTP ${response.status}`)
    error.status = response.status
    error.payload = payload
    throw error
  }
  return payload
}

export function apiGet(path) {
  // 总览、状态轮询和历史查询都是幂等 GET；本机高并发实验结束后的短暂
  // socket 回收窗口不应直接让页面显示 Failed to fetch
  return request(path, { retries: 2 })
}

export function apiPost(path, body = {}) {
  return request(path, { method: 'POST', body: JSON.stringify(body) })
}
