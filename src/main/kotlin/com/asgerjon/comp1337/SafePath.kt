package com.asgerjon.comp1337

import java.nio.file.Path

/**
 * Guards archive extraction: every entry and every symlink target must
 * stay inside the extraction root, or extraction stops.
 */
object SafePath {
  /** Resolves the archive entry [name] under [root], refusing escapes. */
  fun entry(root: Path, name: String): Path {
    val base = root.normalize()
    val target = base.resolve(name).normalize()
    if (target == base || !target.startsWith(base)) {
      throw Comp1337Exception("Archive entry '$name' escapes $root")
    }
    return target
  }

  /**
   * Checks that a symlink at [link] pointing to [target] resolves inside
   * [root]. Absolute targets are refused outright.
   */
  fun linkTarget(root: Path, link: Path, target: String): Path {
    val relative = Path.of(target)
    val resolved = link.parent.resolve(relative).normalize()
    if (relative.isAbsolute || !resolved.startsWith(root.normalize())) {
      throw Comp1337Exception(
        "Archive symlink ${link.fileName} -> '$target' escapes $root"
      )
    }
    return relative
  }
}
