package com.traveltime.plugin.elasticsearch;

import java.net.URI;
import java.security.Permission;
import java.util.function.Supplier;

public enum FetcherSingleton {
   INSTANCE;

   private ProtoFetcher underlying = null;
   private final Object[] lock = new Object[0];

   /**
    * For Elasticsearch versions that never install a SecurityManager (8.19 and 9.1 onwards), where
    * {@code org.elasticsearch.SpecialPermission} is not guaranteed to exist.
    */
   public ProtoFetcher getFetcher(URI uri, String id, String key) {
      return getFetcher(uri, id, key, () -> {
         throw new IllegalStateException("A SecurityManager is installed, but this Elasticsearch version is not expected to use one");
      });
   }

   public ProtoFetcher getFetcher(URI uri, String id, String key, Supplier<Permission> permissionSupplier) {
      if(underlying != null) return underlying;
      synchronized (lock) {
         if(underlying != null) return underlying;
         underlying = new ProtoFetcher(uri, id, key, permissionSupplier);
         return underlying;
      }
   }
}
