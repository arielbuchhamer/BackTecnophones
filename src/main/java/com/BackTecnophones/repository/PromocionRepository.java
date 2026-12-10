package com.BackTecnophones.repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.BackTecnophones.model.Promocion;

public interface PromocionRepository extends MongoRepository<Promocion, String> {

}
