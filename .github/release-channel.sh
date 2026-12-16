#!/usr/bin/env bash
# Called before loading signing secrets. Only the exact preview suffix selects Pre-release.
set -euo pipefail
version=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
if [[ "$GITHUB_REF" == refs/tags/* && "$GITHUB_REF" != "refs/tags/v$version" ]]; then
    echo "::error::Release tag must match versionName" >&2
    exit 1
fi
if [[ "$version" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?-debug\.[1-9][0-9]*$ ]]; then
    preview=true
    latest=false
elif [[ "$version" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; then
    preview=false
    latest=true
else
    echo "::error::Unsupported versionName" >&2
    exit 1
fi
echo "VERSION=$version" >> "$GITHUB_ENV"
echo "preview=$preview" >> "$GITHUB_OUTPUT"
echo "latest=$latest" >> "$GITHUB_OUTPUT"
