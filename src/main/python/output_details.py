import json

def output_metadata(path):
    """Read Kindle/EPUB metadata without running the conversion pipeline."""
    from ebook_converter_lib import read_metadata
    result = read_metadata(path)
    if not result["success"]:
        raise ValueError(result["message"])
    metadata = result["metadata"]
    return json.dumps({
        "title": metadata.get("title") or "",
        "author": ", ".join(metadata.get("authors") or []),
        "language": (metadata.get("languages") or [""])[0],
    })
