#!/usr/bin/env bash
set -euo pipefail

version=$1 target=$2 android=$3 out=$4
: "${GH_REPO:?Set GH_REPO to the release repository}"
[[ "$version" =~ ^[0-9]+(\.[0-9]+)+$ && "$target" =~ ^[0-9a-f]{40}$ && "$android" =~ ^(true|false)$ ]]

apk_names=(
  "ANNUMSX2-${version}-legacy-armv8.0-sdk26.apk"
  "ANNUMSX2-${version}-a11-armv8.2-sdk30.apk"
  "ANNUMSX2-${version}-a13-armv8.2-sdk33.apk"
  "ANNUMSX2-${version}-a15-armv8.2-sdk35.apk"
)
linux_name="ANNUMSX2-${version}-Linux-arm64.AppImage"
names=("$linux_name")
if [[ "$android" == true ]]; then
  names=("${apk_names[@]}" "$linux_name")
fi

fail() {
  printf '::error::%s\n' "$*" >&2
  exit 1
}
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
for name in "${names[@]}"; do
  path="$out/$name"
  [[ -f "$path" && -s "$path" ]] || fail "Missing or empty staged asset: $name"
  hash=$(sha256sum < "$path")
  printf '%s\t%s\tsha256:%s\tuploaded\n' "$name" "$(stat -c %s "$path")" "${hash%% *}" >> "$tmp/expected"
done
printf '%s\n' "${names[@]}" > "$tmp/names"
printf '%s\n' "${apk_names[@]}" > "$tmp/apk-names"

# Recheck after the builds, before any upload or deletion. A published release
# (immutable or not) must never be edited by this staging workflow.
tagged=$(gh api "repos/$GH_REPO/git/ref/tags/$version" --jq '.object.sha')
[[ "$tagged" == "$target" ]] || fail "Tag $version does not point at the built commit."
release=$(gh api --paginate "repos/$GH_REPO/releases?per_page=100" |
  jq -ces --arg vn "$version" '[.[][] | select(.tag_name == $vn)] |
      if length == 1 then .[0] else error("expected exactly one release for tag") end')
jq -e '.draft == true and .prerelease == false' <<< "$release" >/dev/null ||
  fail "Release $version is not a stable draft. Do not modify published releases."
id=$(jq -er '.id | numbers' <<< "$release")
read_assets() {
  gh api --paginate "repos/$GH_REPO/releases/$id/assets?per_page=100" | jq -ces '[.[][]]'
}

if [[ "$android" == true ]]; then
  remote=$(read_assets)
  # Old in-app updaters choose the first APK. Only remove known release-owned
  # APKs, in order to upload them afresh in the supported order. Stop before
  # writing if handcrafted/unexpected APKs could change which APK users get.
  jq -e --rawfile names "$tmp/apk-names" '
    ($names|split("\n")) as $allowed |
    all(.[]; .name as $name | ($name|ascii_downcase|endswith(".apk")|not) or ($allowed|index($name) != null))
    ' <<< "$remote" >/dev/null || fail "Draft contains an unexpected APK. Review it before retrying."
  jq -r '.[] | .name | select(endswith(".apk"))' <<< "$remote" > "$tmp/delete"
  while IFS= read -r name; do
    gh release delete-asset "$version" "$name" --repo "$GH_REPO" --yes
  done < "$tmp/delete"
  for name in "${apk_names[@]}"; do
    gh release upload "$version" "$out/$name" --repo "$GH_REPO"
  done
fi
gh release upload "$version" "$out/$linux_name" --repo "$GH_REPO" --clobber

remote=$(read_assets)
if [[ "$android" == true ]]; then
  jq -r '.[] | .name | select(ascii_downcase|endswith(".apk"))' <<< "$remote" > "$tmp/actual-apk-names"
  diff -u "$tmp/apk-names" "$tmp/actual-apk-names" || fail "Release APK order differs. Do not publish this draft."
fi
jq -r --rawfile names "$tmp/names" '
  ($names|split("\n")) as $expected | .[] |
  select(.name as $name | $expected|index($name) != null) |
  [.name, (.size|tostring), .digest, .state] | @tsv
  ' <<< "$remote" | sort > "$tmp/actual"
sort -o "$tmp/expected" "$tmp/expected"
diff -u "$tmp/expected" "$tmp/actual" || fail "Draft asset sizes, digests or upload states differ. Do not publish."
echo "Verified draft $version in $GH_REPO; it was not published."
