export async function api(path, { method = "GET", data } = {}) {
  const response = await fetch("/api" + path, {
    method,
    headers: data === undefined ? {} : { "Content-Type": "application/json" },
    body: data === undefined ? undefined : JSON.stringify(data)
  });
  const result = await response.json().catch(() => null);
  if (!response.ok) {
    const error = new Error(result?.message || "服务暂时不可用，请稍后重试");
    error.status = response.status;
    throw error;
  }
  return result;
}
