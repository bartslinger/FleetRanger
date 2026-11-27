//! OAuth: apps such as AI assistants act for a user with tokens FleetRanger
//! issues, after the user allowed it on the consent page. Each token is for
//! one resource (e.g. `/mcp`) and its scopes; what a resource then allows is
//! that resource's business. See "Identity and access" in docs/architecture.md.

mod apps;
mod db;

pub mod routes;

pub use db::{HeldAppRoles, held_app_roles};

use std::{net::SocketAddr, sync::Arc};

use axum::{
    extract::ConnectInfo,
    http::{header, request::Parts},
};
use base64::Engine;
use sha2::{Digest, Sha256};
use sqlx::PgConnection;
use uuid::Uuid;

use crate::auth::{Actor, Impersonator};
use crate::db::{System, Tenants};

/// What an assistant needs over MCP: the public API's scopes for what its
/// tools read. `/mcp` takes a token only with all of them, so every tool
/// works.
pub const MCP_SCOPES: &[&str] = &[
    "sessions:read",
    "flights:list",
    "groups:list",
    "areas:list",
    "equipment:list",
];

/// What an app can be allowed to do with the public API: per resource and
/// level, a level including the ones below it (see docs/api-v1.md). Only
/// the scopes its endpoints use; writes come later.
pub const API_SCOPES: &[&str] = &[
    "sessions:list",
    "sessions:read",
    "flights:list",
    "flights:read",
    "groups:list",
    "areas:list",
    "areas:read",
    "equipment:list",
];

/// What an app gets from the public API when it names no scopes: all but
/// the flights' tracks (`flights:read`), which it gets only by asking for
/// them, so a scope added later never reaches an app unasked.
pub const API_DEFAULT_SCOPES: &[&str] = &[
    "sessions:list",
    "sessions:read",
    "flights:list",
    "groups:list",
    "areas:list",
    "areas:read",
    "equipment:list",
];

/// How long a code from the consent page is valid.
const CODE_SECONDS: f64 = 60.0;
/// How long an access token is valid; the app refreshes it after that.
const ACCESS_SECONDS: f64 = 3600.0;
/// A connection ends after this many days without use, like a login session.
const IDLE_DAYS: i32 = 30;

/// What the install offers apps (`FLEETRANGER_MCP`, `FLEETRANGER_API`), so
/// the web app offers connected apps only where they can connect.
#[derive(Clone, Copy)]
pub struct AppsOn {
    pub mcp: bool,
    pub api: bool,
}

/// The install as an authorization server: its own address (the issuer) and
/// the resources it issues tokens for.
#[derive(Clone)]
pub struct OAuth {
    pub issuer: String,
    pub resources: Arc<[Resource]>,
}

/// A part of FleetRanger that takes access tokens, such as
/// `https://fleet.example.org/mcp`, and the scopes it knows.
pub struct Resource {
    pub url: String,
    pub scopes: &'static [&'static str],
    /// What an app gets when it names no scopes.
    pub defaults: &'static [&'static str],
}

impl OAuth {
    fn resource(&self, url: &str) -> Option<&Resource> {
        self.resources.iter().find(|resource| resource.url == url)
    }
}

/// What a request's bearer token is worth for a resource and scope.
pub enum Bearer {
    /// A valid access token for them, acting for this user, with all the
    /// scopes the user allowed, for the app it belongs to.
    Valid {
        actor: Box<Actor>,
        scopes: Vec<String>,
        client_id: Uuid,
    },
    /// No bearer token.
    Missing,
    /// Unknown or expired, for another resource, or its user may no longer
    /// log in (RFC 6750: `invalid_token`): the app needs a new one.
    Invalid,
    /// Valid for this resource, but without a scope it needs
    /// (`insufficient_scope`).
    Insufficient,
}

/// Checks the request's access token against this resource and these
/// scopes, all of which it must have. The token says which organisation the
/// request is in, so it is looked up across organisations.
pub async fn bearer(
    system: &System,
    tenants: &Tenants,
    parts: &Parts,
    resource: &str,
    scopes: &[&str],
) -> sqlx::Result<Bearer> {
    let Some(token) = parts
        .headers
        .get(header::AUTHORIZATION)
        .and_then(|value| value.to_str().ok())
        .and_then(|value| value.strip_prefix("Bearer "))
    else {
        return Ok(Bearer::Missing);
    };
    let Some(access) = db::use_access(&mut *system.acquire().await?, &sha256(token)).await? else {
        return Ok(Bearer::Invalid);
    };
    if access.resource != resource {
        return Ok(Bearer::Invalid);
    }
    if !scopes
        .iter()
        .all(|scope| access.scopes.iter().any(|granted| granted == scope))
    {
        return Ok(Bearer::Insufficient);
    }
    let peer = parts
        .extensions
        .get::<ConnectInfo<SocketAddr>>()
        .map(|ConnectInfo(peer)| *peer);
    let Some(peer) = peer else {
        return Ok(Bearer::Invalid);
    };
    let mut db = tenants.connect(access.organisation_id).await?;
    let actor = Actor {
        user_id: access.user_id,
        organisation_id: access.organisation_id,
        grants: crate::auth::grants(&mut db, access.user_id).await?,
        // The audit log will name the connection here rather than a login session.
        login_session_id: access.grant_id,
        ip: crate::auth::client_ip(&parts.headers, peer),
        email: Some(access.email),
        impersonated_by: access
            .impersonated_by
            .zip(access.impersonator_name)
            .map(|(user_id, name)| Impersonator { user_id, name }),
        name: access.name,
    };
    Ok(Bearer::Valid {
        actor: Box::new(actor),
        scopes: access.scopes,
        client_id: access.client_id,
    })
}

/// Ends the app connections an admin made while impersonating someone: at
/// Stop impersonating, switching to someone else, and logging out.
pub async fn end_impersonation(db: &mut PgConnection, admin: Uuid) -> sqlx::Result<()> {
    db::end_impersonation(db, admin).await
}

/// Removes expired codes, idle connections and apps that were never
/// connected, every hour while the server runs.
pub async fn clean_up_hourly(system: System) {
    let mut hourly = tokio::time::interval(std::time::Duration::from_secs(3600));
    loop {
        hourly.tick().await;
        let system = system.clone();
        // A task of its own, so a panic ends only this round.
        let cleaned = tokio::spawn(async move {
            // Every organisation's at once.
            let mut system = system.acquire().await?;
            db::clean_up(&mut system, IDLE_DAYS).await
        });
        match cleaned.await {
            Ok(Ok(_)) => {}
            Ok(Err(error)) => tracing::error!(%error, "cleaning up OAuth data"),
            Err(error) => tracing::error!(%error, "cleaning up OAuth data stopped"),
        }
    }
}

/// Codes and tokens are stored only as this hash.
fn sha256(token: &str) -> Vec<u8> {
    Sha256::digest(token.as_bytes()).to_vec()
}

/// A random token, 32 bytes in base64url.
fn random_token() -> String {
    openidconnect::CsrfToken::new_random_len(32).into_secret()
}

/// Whether a PKCE verifier matches its S256 challenge.
fn pkce_matches(verifier: &str, challenge: &str) -> bool {
    let digest = Sha256::digest(verifier.as_bytes());
    base64::engine::general_purpose::URL_SAFE_NO_PAD.encode(digest) == challenge
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The example from RFC 7636, appendix B.
    #[test]
    fn pkce_follows_the_rfc() {
        let verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        assert!(pkce_matches(
            verifier,
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        ));
        assert!(!pkce_matches(
            verifier,
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cN"
        ));
    }
}
