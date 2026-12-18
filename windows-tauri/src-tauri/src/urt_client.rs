// URT Control Channel Client (port 8765, NDJSON)
// Implements the catalog contract exactly:
//   request: {"id":"uuid","type":"...","payload":{...}}
//   reply:   {"id":"uuid","ok":true|false,"error":{"code","message"},"data":{...}}
//
// Every call opens a fresh connection, writes one JSON line, reads one JSON
// line and closes. This is intentionally simple: it is robust against a phone
// service restart and needs no long-lived background task for one-shot commands.
// Streaming endpoints (camera/mic) are handled separately by phone.rs.

use anyhow::{anyhow, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::time::Duration;
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};
use tokio::net::TcpStream;
use uuid::Uuid;

pub const DEFAULT_CONTROL_PORT: u16 = 8765;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct UrtError {
    #[serde(default)]
    pub code: String,
    #[serde(default)]
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UrtResponse {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub ok: bool,
    #[serde(default)]
    pub error: Option<UrtError>,
    #[serde(default)]
    pub data: Value,
}

/// One-shot request/response over TCP 8765.
pub async fn call(host: &str, port: u16, msg_type: &str, payload: Value, timeout_ms: u64) -> Result<UrtResponse> {
    let addr = format!("{}:{}", host, port);
    let mut stream = tokio::time::timeout(
        Duration::from_millis(timeout_ms),
        TcpStream::connect(&addr),
    )
    .await
    .with_context(|| format!("Cannot connect to {}:{} (is the URT service running?)", host, port))??;

    let id = Uuid::new_v4().to_string();
    let request = json!({ "id": id, "type": msg_type, "payload": payload });
    let mut line = serde_json::to_string(&request)?;
    line.push('\n');
    stream.write_all(line.as_bytes()).await?;
    stream.flush().await?;

    let mut reader = BufReader::new(stream);
    let mut reply = String::new();
    let read = tokio::time::timeout(
        Duration::from_millis(timeout_ms),
        reader.read_line(&mut reply),
    )
    .await
    .with_context(|| format!("No reply from {}:{} for {}", host, port, msg_type))??;

    if read == 0 {
        return Err(anyhow!("Phone closed the connection without replying to {}", msg_type));
    }

    let response: UrtResponse = serde_json::from_str(reply.trim())
        .with_context(|| format!("Invalid JSON reply from phone: {}", reply.trim()))?;

    if response.id != id && !response.id.is_empty() {
        return Err(anyhow!("Reply id mismatch (expected {}, got {})", id, response.id));
    }
    Ok(response)
}

/// Convenience: call and return `data` as JSON, or a clean error string.
pub async fn call_data(host: &str, port: u16, msg_type: &str, payload: Value) -> Result<Value> {
    call_data_with_timeout(host, port, msg_type, payload, 5000).await
}

/// Same as `call_data` but with a caller-controlled timeout.
pub async fn call_data_with_timeout(
    host: &str,
    port: u16,
    msg_type: &str,
    payload: Value,
    timeout_ms: u64,
) -> Result<Value> {
    let r = call(host, port, msg_type, payload, timeout_ms).await?;
    if !r.ok {
        let err = r.error.unwrap_or_default();
        return Err(anyhow!("{}: {}", err.code, err.message));
    }
    Ok(r.data)
}

/// Ping used by device discovery / status.
pub async fn ping(host: &str, port: u16) -> Result<Value> {
    call_data(host, port, "ping", json!({})).await
}

/// get_info used by the device card (model, battery, charging, wifi ip).
pub async fn get_info(host: &str, port: u16) -> Result<Value> {
    call_data(host, port, "get_info", json!({})).await
}

/// Probe a host quickly (short timeout) — used by LAN scan.
pub async fn probe(host: &str, port: u16) -> Option<Value> {
    call(host, port, "ping", json!({}), 600).await.ok().and_then(|r| if r.ok { Some(r.data) } else { None })
}
