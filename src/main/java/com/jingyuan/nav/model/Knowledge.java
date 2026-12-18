package com.jingyuan.nav.model;

import java.util.List;

public class Knowledge {
    public Long id;
    public String title;
    public String content;
    public String remark;
    public Integer likeCount;
    public String opUser;
    public String createdAt;
    public String updatedAt;
    public Integer docCount;
    public Integer imgCount;
    public List<KnowledgeDoc> docs;
    public List<KnowledgeImg> imgs;
}
