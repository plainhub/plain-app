# 远端相机 API

Android 和 iPhone 共用 GraphQL 接口及现有加密 `/hardware` WebSocket。接口不包含系统名称、镜头编号或厂商参数。查看端按每个镜头实际返回的能力显示控件。

## 生命周期

1. 被控设备启用 Hardware Sharing 中的 Camera 并允许系统相机权限。iPhone 上 PlainApp 需要保持前台，进入后台或系统中断采集时关闭会话。
2. 查看端调用 `startHardwareSession(type: CAMERA)`，用返回的 ID 建立现有视频流。`HardwareSession` 只包含会话信息。相机在首帧确认后发布 `ACTIVE`，此时可调用 `cameraControls(id)`。
3. 用 `availableFacings` 判断是否能切换镜头。切换前取消待发送的变焦和补光操作，切换成功后直接使用返回的完整镜头状态。
4. 退出取景页时调用 `stopHardwareSession`。下列操作只允许拥有活动会话的认证客户端调用，服务端根据会话 ID 确定当前镜头。切换期间不接受旧镜头的控制请求。

## 读取镜头能力与状态

```graphql
query CameraControls($id: ID!) {
  cameraControls(id: $id) {
    facing availableFacings minZoomPercent maxZoomPercent zoomPercent torchAvailable torch
  }
}
```

例示返回值为 `{"facing":"BACK","availableFacings":["BACK","FRONT"],"minZoomPercent":50,"maxZoomPercent":800,"zoomPercent":100,"torchAvailable":true,"torch":false}`。倍率以整数百分比表示，100 对应 1×。只有返回范围包含 50 才能请求 0.5×。范围上下限相同则不显示变焦。补光不可用时隐藏开关。

## 切换镜头

```graphql
mutation SwitchLens($id: ID!, $facing: CameraFacing!) {
  setCameraFacing(id: $id, facing: $facing) {
    facing availableFacings minZoomPercent maxZoomPercent zoomPercent torchAvailable torch
  }
}
```

仅切换镜头需要提供目标朝向。服务端等待目标镜头的首帧，返回新镜头的状态，无需再发查询。

## 设置变焦

```graphql
mutation Zoom($id: ID!, $zoom: Int!) {
  setCameraZoom(id: $id, zoomPercent: $zoom) {
    facing availableFacings minZoomPercent maxZoomPercent zoomPercent torchAvailable torch
  }
}
```

例如 `{"id":"session-id","zoom":250}` 将当前镜头设置为 2.5×。使用绝对倍率，双指缩放期间合并待发送的旧值。越界请求会失败。Android 使用 Camera2 倍率控制，不支持时退回传感器裁剪。iPhone 使用 AVFoundation，并将虚拟多摄像头的原生倍率换算成用户看到的倍率。

## 开关连续补光

```graphql
mutation Torch($id: ID!, $enabled: Boolean!) {
  setCameraTorch(id: $id, enabled: $enabled) {
    facing availableFacings minZoomPercent maxZoomPercent zoomPercent torchAvailable torch
  }
}
```

例如 `{"id":"session-id","enabled":true}` 开灯，false 关灯。连续补光适用于预览和录像，不会触发一次性闪光。两种设置均返回操作后的镜头状态，失败时查看端回退到上次确认值。

## 请求关键帧

```graphql
mutation SyncFrame($id: ID!) {
  requestCameraKeyFrame(id: $id)
}
```

返回 true 表示编码器已接受请求或安排下一帧为关键帧。实际数据继续通过视频流发送。拍照或启动录像时触发，普通变焦和补光无需调用。录像按钮立即切换，首个独立可解码帧写入后开始计时。
