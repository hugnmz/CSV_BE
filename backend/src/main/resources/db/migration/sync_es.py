import json
import subprocess
import urllib.request

def main():
    query = """
    SELECT json_build_object(
        '_class', 'com.chosinhvien.backend.listing.document.MarketPostDocument',
        'id', p.id::text,
        'title', p.title,
        'description', p.description,
        'status', p.status,
        'price', p.price::float8,
        'categoryId', p.category_id::text,
        'categoryName', c.name,
        'isTextbook', c.is_textbook,
        'courseCode', tb.course_code,
        'schoolId', p.school_id::text,
        'schoolName', s.name,
        'locationId', p.location_id::text,
        'sellerId', p.seller_id::text,
        'sellerName', u.full_name,
        'sellerAvatarUrl', u.avatar_url,
        'sellerReputationScore', u.reputation_score::float8,
        'thumbnailUrl', (
            SELECT COALESCE(ma.thumbnail_object_key, ma.object_key)
            FROM market_post_media pm 
            JOIN media_assets ma ON pm.media_asset_id = ma.id 
            WHERE pm.market_post_id = p.id 
            ORDER BY pm.sort_order ASC 
            LIMIT 1
        ),
        'viewCount', p.view_count,
        'commentCount', (
            SELECT count(*) 
            FROM comments com 
            WHERE com.market_post_id = p.id AND com.is_deleted = false
        ),
        'createdAt', to_char(p.created_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'),
        'updatedAt', to_char(p.updated_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"')
    )
    FROM market_posts p
    LEFT JOIN categories c ON c.id = p.category_id
    LEFT JOIN schools s ON s.id = p.school_id
    LEFT JOIN users u ON u.id = p.seller_id
    LEFT JOIN textbook_market_post_details tb ON tb.market_post_id = p.id
    WHERE p.status = 'ACTIVE';
    """

    res = subprocess.run(
        ["docker", "exec", "-i", "postgres-db", "psql", "-U", "sa", "-d", "csv", "-t", "-A", "-c", query],
        capture_output=True,
        text=True,
        check=True
    )

    lines = res.stdout.strip().split("\n")
    print(f"Lấy được {len(lines)} bài đăng ACTIVE từ PostgreSQL.")

    bulk_lines = []
    for line in lines:
        if not line.strip():
            continue
        doc = json.loads(line)
        post_id = doc["id"]
        # Elasticsearch bulk header
        bulk_lines.append(json.dumps({"index": {"_index": "market_posts", "_id": post_id}}))
        bulk_lines.append(json.dumps(doc))

    bulk_body = "\n".join(bulk_lines) + "\n"
    
    req = urllib.request.Request(
        "http://localhost:9200/_bulk",
        data=bulk_body.encode("utf-8"),
        headers={"Content-Type": "application/x-ndjson"},
        method="POST"
    )

    with urllib.request.urlopen(req) as response:
        result = json.loads(response.read().decode("utf-8"))
        has_errors = result.get("errors", False)
        print(f"ES Bulk result: errors={has_errors}, items={len(result.get('items', []))}")
        if has_errors:
            for item in result.get("items", []):
                for op, detail in item.items():
                    if "error" in detail:
                        print(f"Error indexing {detail.get('_id')}: {detail['error']}")

if __name__ == "__main__":
    main()
