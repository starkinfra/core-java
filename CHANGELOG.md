# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/)
and this project adheres to the following versioning pattern:

Given a version number MAJOR.MINOR.PATCH, increment:

- MAJOR version when the **API** version is incremented. This may include backwards incompatible changes;
- MINOR version when **breaking changes** are introduced OR **new functionalities** are added in a backwards compatible manner;
- PATCH version when backwards compatible bug **fixes** are implemented.


## [Unreleased]

## [0.9.0] - 2026-12-18
### Changed
- starkbank-ecdsa to v3.0.0

## [0.8.0] - 2026-12-11
### Changed
- signature verification tries the cached Stark public key first and, if it does not match, fetches up to 10 keys in a single request and tries each of them. Only the first usable key (readable and secp256k1) is cached, so a cached key stays trusted until a verification that it does not match fetches the list again

### Fixed
- signature verification skips a listed public key that the library cannot read or that is not secp256k1, instead of raising a raw exception
- signature verification makes a single public key request, where a cold cache with no matching key made two
- an empty list of public keys, or one without a usable key, discards the cached key and ends in InvalidSignatureError; a transport error keeps the cached key
- a public key response that is not JSON or has no list of `publicKeys` raises UnknownError instead of a raw exception
- a signature with a zero `r` or `s`, or one not below the curve order, raises InvalidSignatureError without any request; a negative INTEGER does too only with assertions enabled (`-ea`), otherwise it costs one request before InvalidSignatureError
- InputErrors from an HTTP 400 without `errors`, or with a body that is not a JSON object, has an empty list instead of raising a NullPointerException or a JsonSyntaxException; in the second case getMessage() no longer contains the body

## [0.7.1] - 2026-12-07
### Fixed
- public key refresh on a failed signature verification, which returned the cached key instead of fetching it again

## [0.7.0] - 2026-11-24
### Added
- patchMulti method, the PATCH counterpart of post, to update several resources in one request

## [0.6.0] - 2026-10-15
### Added
- plural of resource names ending in "ch", "sh" or "x", which now take "es" (speech becomes speeches)

## [0.5.0] - 2025-05-07
### Changed
- Update starkbank-ecdsa to v2.0.0

## [0.4.3] - 2025-09-29
### Fixed
- UnknownError import

## [0.4.2] - 2025-07-24
### Added
- option to change timeout settings

## [0.4.1] - 2025-07-02
### Fixed
- query param on delete method

## [0.4.0] - 2025-05-21
### Added
- query param to delete method
- postSubResource method

## [0.3.0] - 2024-09-16
### Added
- Marketplace app user type
### Fixed
- Marketplace app docstring
- Marketplace app class name
- Marketplace app folder name

## [0.2.0] - 2024-07-12
### Added
- Settings to starkcore

## [0.1.0] - 2024-07-11
### Added 
- request methods
- starkcore API basic functionalities for starkbank and starkinfra
