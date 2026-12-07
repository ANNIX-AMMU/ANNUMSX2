#!/usr/bin/env bash
set -euo pipefail

tag=$1 target=$2 title=$3 notes=$4
shift 4
[[ "$tag" =~ ^nightly-[0-9]{8}(-recovery)?$ && "$target" =~ ^[0-9a-f]{40}$ && $# -gt 0 ]]
: "${GH_REPO:?Set GH_REPO to the fork repository}"

expected=$(mktemp)
trap 'rm -f -- "$expected"' EXIT
printf '\n## Downloads in this prerelease\n\n' >> "$notes"
for asset in "$@"; do
  test -s "$asset"
  name=${asset##*/}
  [[ "$name" =~ ^ANNUMSX2-nightly-[A-Za-z0-9.-]+$ ]]
  hash=$(sha256sum < "$asset")
  printf '%s\t%s\t%s\tuploaded\n' "$name" "$(stat -c %s "$asset")" "sha256:${hash%% *}" >> "$expected"
  printf -- '- `%s`\n' "$name" >> "$notes"
done
# A desktop-only release must say explicitly that there is no APK.
if ! grep -q -- '-Android-arm64\.apk' "$expected"; then
  printf '\nAndroid APK unavailable in this prerelease.\n' >> "$notes"
fi
sort -o "$expected" "$expected"

# Query the authenticated release list so both drafts and published releases
# are visible. A failed lookup must stop before any release write.
lookup() {
  gh api --paginate "repos/$GH_REPO/releases?per_page=100" |
    jq -cs --arg tag "$tag" '[.[][] | select(.tag_name == $tag)] |
      if length > 1 then error("multiple releases for tag") else .[0] end'
}

# target_commitish is ignored when the tag already exists. Resolve the tag if
# present, using the git remote API via the paginated matching-refs endpoint.
refs=$(gh api --paginate "repos/$GH_REPO/git/matching-refs/tags/$tag" |
  jq -ces --arg ref "refs/tags/$tag" '[.[][] | select(.ref == $ref)]')
if [[ "$refs" != '[]' ]]; then
  tagged_commit=$(gh api "repos/$GH_REPO/commits/$tag" --jq .sha)
  [[ "$tagged_commit" == "$target" ]] || { echo "Tag points to a different commit." >&2; exit 1; }
fi

release=$(lookup)
if [[ "$release" == null ]]; then
  gh release create "$tag" --repo "$GH_REPO" --target "$target" --title "$title" \
    --notes-file "$notes" --draft --prerelease --latest=false
  release=$(lookup)
fi

if ! jq -e --arg target "$target" \
  '.draft == true and .prerelease == true and .target_commitish == $target' <<< "$release" >/dev/null; then
  echo "Refusing to modify $tag: expected a draft prerelease for $target." >&2
  exit 1
fi


id=$(jq -er '.id' <<< "$release")
assets() {
  gh api --paginate "repos/$GH_REPO/releases/$id/assets?per_page=100" | jq -ces '[.[][]]'
}

# A failed upload leaves a draft. Retry matching filenames, but stop if a
# prior attempt or manual upload left files outside the current asset set.
remote=$(assets)
if ! jq -e --rawfile expected "$expected" '
  ($expected | split("\n") | map(split("\t")[0])) as $names |
  all(.[]; .name as $name | $names | index($name) != null)
  ' <<< "$remote" >/dev/null; then
  echo "Draft contains unexpected assets. Review the draft before retrying." >&2
  exit 1
fi

gh release upload "$tag" --repo "$GH_REPO" --clobber "$@"
remote=$(assets)
if ! jq -er '.[] | [.name, (.size | tostring), .digest, .state] | @tsv' \
  <<< "$remote" | sort | diff - "$expected"; then
  echo "Uploaded assets differ from the local files. Leaving the release in draft." >&2
  exit 1
fi

gh api --method PATCH "repos/$GH_REPO/releases/$id" \
  -F draft=false -F prerelease=true -f make_latest=false -F "body=@$notes" \
  --jq '.html_url'
