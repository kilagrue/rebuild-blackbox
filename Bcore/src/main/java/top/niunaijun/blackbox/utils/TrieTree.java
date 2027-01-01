package top.niunaijun.blackbox.utils;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;

public class TrieTree {

    //The root node of TrieTree
    private final TrieNode root = new TrieNode();

    //The node type of TrieTree
    private static class TrieNode {
        char content;
        String word;
        boolean isEnd = false; // This node is whether the end of a word
        List<TrieNode> children = new LinkedList<>();

        public TrieNode() {}

        public TrieNode(char content, String word) {
            this.content = content;
            this.word    = word;
        }


        @Override
        public boolean equals(Object object) {
            if (object instanceof TrieNode) {
                return ((TrieNode) object).content == content;
            }
            return false;
        }

        public TrieNode nextNode(char content) {
            for (TrieNode childNode : children) {
                if (childNode.content == content)
                    return childNode;
            }
            return null;
        }
    }

    public void add(String word) {
        TrieNode current = root;
        StringBuilder wordBuilder = new StringBuilder();
        for (int index = 0; index < word.length(); ++index) {
            char content = word.charAt(index);
            wordBuilder.append(content);
            TrieNode node = new TrieNode(content, wordBuilder.toString());
            if (current.children.contains(node)) {
                current = current.nextNode(content);
            } else {
                current.children.add(node);
                current = node;
            }

            if (index == (word.length() - 1))
                current.isEnd = true;
        }
    }

    public void addAll(List<String> words) {
        for (String word : words) {
            add(word);
        }
    }

    // Match complete path components, preferring e.g. /pkg/lib over /pkg.
    public String search(String path) {
        TrieNode current = root;
        String best = null;
        for (int i = 0; i < path.length(); i++) {
            current = current.nextNode(path.charAt(i));
            if (current == null) break;
            if (current.isEnd && (i + 1 == path.length() || path.charAt(i + 1) == '/')) {
                best = current.word;
            }
        }
        return best;
    }

    public String redirect(String path, Map<String, String> rules, TrieTree exclusions) {
        if (exclusions.search(path) != null) return path;
        String prefix = search(path);
        if (prefix == null) return path;
        String target = rules.get(prefix);
        return target == null ? path : target + path.substring(prefix.length());
    }
}
